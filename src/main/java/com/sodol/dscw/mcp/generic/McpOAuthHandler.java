package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * OAuth 2.1 handler for MCP servers.
 * Implements authorization code flow with PKCE (S256).
 *
 * Endpoints:
 * - /.well-known/oauth-authorization-server — Authorization server metadata
 * - /.well-known/oauth-protected-resource/mcp — Protected resource metadata
 * - /authorize — Authorization endpoint
 * - /token — Token endpoint
 */
public class McpOAuthHandler {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL)
        .enable(SerializationFeature.INDENT_OUTPUT)
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final McpSettingsCfg settings;
    private final String logName;
    private final Path filePath;  // null = in-memory mode

    // OAuth state
    private final Map<String, AuthCode> authCodes = new ConcurrentHashMap<>();
    private final Map<String, TokenInfo> accessTokens = new ConcurrentHashMap<>();
    private final Map<String, String> refreshTokens = new ConcurrentHashMap<>();

    // Records for JSON serialization
    public record AuthCode(String clientId, String redirectUri, String codeChallenge, Instant expiry) {}
    public record TokenInfo(String clientId, Instant expiry) {}

    /**
     * Create OAuth handler in in-memory mode (no persistence).
     */
    public McpOAuthHandler(McpSettingsCfg settings, String logName) {
        this(settings, logName, null, null);
    }

    /**
     * Create OAuth handler with optional persistence.
     *
     * @param configDirectory Directory for token file, or null for in-memory mode
     * @param tokenFileName   Filename for tokens (e.g., "mayak_oauth_tokens.json")
     */
    public McpOAuthHandler(McpSettingsCfg settings, String logName, Path configDirectory, String tokenFileName) {
        this.settings = settings;
        this.logName = logName;
        this.filePath = configDirectory != null ? configDirectory.resolve(tokenFileName) : null;
    }

    /**
     * Load persisted tokens from file.
     * Call after construction, before server starts.
     * No-op in in-memory mode.
     */
    public void load() {
        if (filePath == null || !Files.exists(filePath)) {
            return;
        }

        try {
            String content = Files.readString(filePath);
            JsonNode root = JSON.readTree(content);
            Instant now = Instant.now();

            // Load auth codes (skip expired)
            JsonNode codesNode = root.get("authCodes");
            if (codesNode != null && codesNode.isObject()) {
                for (var entry : (Iterable<Map.Entry<String, JsonNode>>) codesNode::fields) {
                    AuthCode code = JSON.treeToValue(entry.getValue(), AuthCode.class);
                    if (code.expiry().isAfter(now)) {
                        authCodes.put(entry.getKey(), code);
                    }
                }
            }

            // Load access tokens (skip expired)
            JsonNode accessNode = root.get("accessTokens");
            if (accessNode != null && accessNode.isObject()) {
                for (var entry : (Iterable<Map.Entry<String, JsonNode>>) accessNode::fields) {
                    TokenInfo info = JSON.treeToValue(entry.getValue(), TokenInfo.class);
                    if (info.expiry().isAfter(now)) {
                        accessTokens.put(entry.getKey(), info);
                    }
                }
            }

            // Load refresh tokens (skip if access token was expired/removed)
            JsonNode refreshNode = root.get("refreshTokens");
            if (refreshNode != null && refreshNode.isObject()) {
                for (var entry : (Iterable<Map.Entry<String, JsonNode>>) refreshNode::fields) {
                    String accessToken = entry.getValue().asText();
                    if (accessTokens.containsKey(accessToken)) {
                        refreshTokens.put(entry.getKey(), accessToken);
                    }
                }
            }

            log.info("Loaded OAuth tokens: {} auth codes, {} access tokens, {} refresh tokens",
                authCodes.size(), accessTokens.size(), refreshTokens.size());

        } catch (Exception e) {
            log.error("Failed to load OAuth tokens from {}: {}", filePath, e.getMessage(), e);
        }
    }

    /**
     * Persist tokens to file.
     * No-op in in-memory mode.
     */
    private void persist() {
        if (filePath == null) return;

        try {
            Files.createDirectories(filePath.getParent());
            Map<String, Object> data = Map.of(
                "authCodes", authCodes,
                "accessTokens", accessTokens,
                "refreshTokens", refreshTokens
            );
            String content = JSON.writeValueAsString(data);
            Files.writeString(filePath, content);
            log.trace("Persisted OAuth tokens to {}", filePath);
        } catch (IOException e) {
            log.error("Failed to persist OAuth tokens to {}: {}", filePath, e.getMessage());
        }
    }

    /**
     * Register OAuth endpoints with the HTTP server.
     */
    public void registerEndpoints(HttpServer server) {
        server.createContext("/.well-known/oauth-authorization-server", this::handleAuthServerMetadata);
        server.createContext("/.well-known/oauth-protected-resource", this::handleProtectedResourceMetadata);
        server.createContext("/authorize", this::handleAuthorize);
        server.createContext("/token", this::handleToken);
    }

    /**
     * Validate an access token.
     * @return true if token is valid and not expired
     */
    public boolean validateToken(String token) {
        TokenInfo info = accessTokens.get(token);
        return info != null && info.expiry.isAfter(Instant.now());
    }

    // ======================== Endpoints ========================

    private void handleAuthServerMetadata(HttpExchange ex) throws IOException {
        if (!settings.isAuthEnabled()) {
            ex.sendResponseHeaders(404, -1);
            ex.close();
            return;
        }
        String baseUrl = getBaseUrl(ex);
        sendJson(ex, 200, Map.of(
            "issuer", baseUrl,
            "authorization_endpoint", baseUrl + "/authorize",
            "token_endpoint", baseUrl + "/token",
            "response_types_supported", List.of("code"),
            "grant_types_supported", List.of("authorization_code", "refresh_token"),
            "code_challenge_methods_supported", List.of("S256"),
            "token_endpoint_auth_methods_supported", List.of("client_secret_post")
        ));
    }

    private void handleProtectedResourceMetadata(HttpExchange ex) throws IOException {
        if (!settings.isAuthEnabled()) {
            ex.sendResponseHeaders(404, -1);
            ex.close();
            return;
        }
        String baseUrl = getBaseUrl(ex);
        sendJson(ex, 200, Map.of(
            "resource", baseUrl + "/mcp",
            "authorization_servers", List.of(baseUrl),
            "scopes_supported", List.of("mcp:tools"),
            "bearer_methods_supported", List.of("header")
        ));
    }

    private void handleAuthorize(HttpExchange ex) throws IOException {
        if (!settings.isAuthEnabled()) {
            ex.sendResponseHeaders(404, -1);
            ex.close();
            return;
        }
        Map<String, String> params = parseQuery(ex.getRequestURI().getQuery());
        String clientId = params.get("client_id");
        String redirectUri = params.get("redirect_uri");
        String state = params.get("state");
        String codeChallenge = params.get("code_challenge");

        if (!settings.getAuthClientId().equals(clientId)) {
            sendJson(ex, 400, Map.of("error", "invalid_client"));
            return;
        }
        if (codeChallenge == null || !"S256".equals(params.get("code_challenge_method"))) {
            sendJson(ex, 400, Map.of("error", "invalid_request"));
            return;
        }

        String code = generateToken();
        authCodes.put(code, new AuthCode(clientId, redirectUri, codeChallenge, Instant.now().plusSeconds(600)));
        persist();
        String location = redirectUri + "?code=" + code + (state != null ? "&state=" + state : "");
        ex.getResponseHeaders().add("Location", location);
        ex.sendResponseHeaders(302, -1);
        ex.close();
    }

    private void handleToken(HttpExchange ex) throws IOException {
        if (!settings.isAuthEnabled()) {
            ex.sendResponseHeaders(404, -1);
            ex.close();
            return;
        }
        if (!"POST".equals(ex.getRequestMethod())) {
            ex.sendResponseHeaders(405, -1);
            ex.close();
            return;
        }

        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> params = parseQuery(body);

        if (!settings.getAuthClientId().equals(params.get("client_id")) ||
            !settings.getAuthClientSecret().equals(params.get("client_secret"))) {
            sendJson(ex, 401, Map.of("error", "invalid_client"));
            return;
        }

        String grantType = params.get("grant_type");
        if ("authorization_code".equals(grantType)) {
            AuthCode authCode = authCodes.remove(params.get("code"));
            if (authCode == null || authCode.expiry.isBefore(Instant.now())) {
                sendJson(ex, 400, Map.of("error", "invalid_grant"));
                return;
            }
            if (!verifyCodeChallenge(params.get("code_verifier"), authCode.codeChallenge)) {
                sendJson(ex, 400, Map.of("error", "invalid_grant"));
                return;
            }
            String accessToken = generateToken();
            String refreshToken = generateToken();
            accessTokens.put(accessToken, new TokenInfo(authCode.clientId, Instant.now().plusSeconds(3600)));
            refreshTokens.put(refreshToken, accessToken);
            persist();
            sendJson(ex, 200, Map.of(
                "access_token", accessToken,
                "token_type", "Bearer",
                "expires_in", 3600,
                "refresh_token", refreshToken
            ));
        } else if ("refresh_token".equals(grantType)) {
            String oldAccess = refreshTokens.remove(params.get("refresh_token"));
            if (oldAccess == null) {
                sendJson(ex, 400, Map.of("error", "invalid_grant"));
                return;
            }
            accessTokens.remove(oldAccess);
            String accessToken = generateToken();
            String refreshToken = generateToken();
            accessTokens.put(accessToken, new TokenInfo("client", Instant.now().plusSeconds(3600)));
            refreshTokens.put(refreshToken, accessToken);
            persist();
            sendJson(ex, 200, Map.of(
                "access_token", accessToken,
                "token_type", "Bearer",
                "expires_in", 3600,
                "refresh_token", refreshToken
            ));
        } else {
            sendJson(ex, 400, Map.of("error", "unsupported_grant_type"));
        }
    }

    // ======================== Utilities ========================

    private String generateToken() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private boolean verifyCodeChallenge(String verifier, String challenge) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash).equals(challenge);
        } catch (Exception e) {
            return false;
        }
    }

    private Map<String, String> parseQuery(String query) {
        if (query == null || query.isEmpty()) return Map.of();
        return Arrays.stream(query.split("&"))
            .map(p -> p.split("=", 2))
            .filter(a -> a.length == 2)
            .collect(Collectors.toMap(
                a -> URLDecoder.decode(a[0], StandardCharsets.UTF_8),
                a -> URLDecoder.decode(a[1], StandardCharsets.UTF_8),
                (v1, v2) -> v2
            ));
    }

    private void sendJson(HttpExchange ex, int status, Object obj) throws IOException {
        String jsonStr = JSON.writeValueAsString(obj);
        byte[] bytes = jsonStr.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    private String getBaseUrl(HttpExchange ex) {
        String host = ex.getRequestHeaders().getFirst("Host");
        String proto = ex.getRequestHeaders().getFirst("X-Forwarded-Proto");
        if (proto == null) proto = "http";
        return proto + "://" + host;
    }
}
