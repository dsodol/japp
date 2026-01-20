package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;

import com.sodol.dscw.DSThread;

/**
 * MCP Server Inspector.
 * Reproduces the exact HTTP flow from server logs.
 *
 * <h2>OAuth 2.1 Discovery (per MCP Spec)</h2>
 * Per the MCP Authorization specification (2025-03-26), OAuth discovery endpoints
 * are located at the <b>host root</b>, not relative to the MCP server path.
 *
 * <p>The Authorization Base URL is determined by:
 * <ol>
 *   <li>Taking the MCP server URL</li>
 *   <li>Discarding any path component</li>
 *   <li>Appending the well-known path</li>
 * </ol>
 *
 * <p>Example:
 * <pre>
 * MCP Server URL:     https://api.example.com/v1/mcp
 * Authorization URL:  https://api.example.com/.well-known/oauth-authorization-server
 * </pre>
 *
 * @see <a href="https://modelcontextprotocol.io/specification/2025-03-26/basic/authorization">MCP Authorization Spec</a>
 * @see <a href="https://www.rfc-editor.org/rfc/rfc8414">RFC 8414 - OAuth 2.0 Authorization Server Metadata</a>
 */
public class MCP_Inspector_CLI {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .build();
    
    // Flow state
    private final String baseUrl;
    private final String clientId;
    private final String clientSecret;
    
    private String accessToken;
    private String refreshToken;
    private String sessionId;
    private String protocolVersion;
    private String codeVerifier;

    // SSE stream handling
    private Thread sseThread;
    private volatile boolean sseConnected = false;
    
    // Event listener
    private InspectorFlowListener flowListener;
    
    public MCP_Inspector_CLI(String baseUrl, String clientId, String clientSecret) {
        this.baseUrl = baseUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    /**
     * Extract Authorization Base URL from baseUrl (scheme + host + port, discarding path).
     *
     * <p>Per MCP spec: OAuth discovery endpoints are at host root, not relative to MCP path.
     * Example: "https://sodol.org/ds_proxy/sputnik" -> "https://sodol.org"
     *
     * @return Authorization Base URL for OAuth discovery
     * @see <a href="https://modelcontextprotocol.io/specification/2025-03-26/basic/authorization">MCP Authorization Spec</a>
     */
    private String getHostRoot() {
        try {
            URI uri = new URI(baseUrl);
            String port = uri.getPort() > 0 ? ":" + uri.getPort() : "";
            return uri.getScheme() + "://" + uri.getHost() + port;
        } catch (URISyntaxException e) {
            log.warn("Failed to parse baseUrl, using as-is: {}", e.getMessage());
            return baseUrl;
        }
    }
    
    /**
     * Set listener for flow events.
     */
    public void setFlowListener(InspectorFlowListener listener) {
        this.flowListener = listener;
    }
    
    /**
     * Main inspection flow - one method call per HTTP exchange.
     */
    public void inspectServer() {
        log.info("Starting MCP server inspection: {}", baseUrl);
        notifyInspectionStarted();
        
        try {
            // Phase 1: Unauthorized attempts
            notifyPhaseStarted(1, "Unauthorized Attempts");
            testUnauthorizedInitialize();
            testUnauthorizedSseStream();
            notifyPhaseCompleted(1, "Unauthorized Attempts");
            
            // Phase 2: OAuth discovery
            notifyPhaseStarted(2, "OAuth Discovery");
            discoverProtectedResourceMetadata();
            discoverAuthorizationServerMetadata();
            notifyPhaseCompleted(2, "OAuth Discovery");
            
            // Phase 3: OAuth authorization flow
            notifyPhaseStarted(3, "OAuth Authorization");
            String authCode = performAuthorizationRequest();
            exchangeCodeForToken(authCode);
            notifyPhaseCompleted(3, "OAuth Authorization");
            
            // Phase 4: MCP operations
            notifyPhaseStarted(4, "MCP Operations");
            initializeMcpSession();
            sendInitializedNotification();
            openSseStream();  // Open SSE before tools/list (matches production flow)
            listAvailableTools();
            callEchoTool();
            notifyPhaseCompleted(4, "MCP Operations");

            log.info("Inspection completed successfully");
            notifyInspectionCompleted(true);

        } catch (Exception e) {
            log.error("Inspection failed", e);
            notifyInspectionFailed("unknown", e);
            notifyInspectionCompleted(false);
            throw e;
        } finally {
            closeSseStream();
        }
    }
    
    // ======================== Phase 1: Unauthorized Attempts ========================
    
    private void testUnauthorizedInitialize() {
        String body = createInitializeRequest();
        HttpResponse<String> resp = postMcp(body, null, null);
        notifyUnauthorizedAttempt("/mcp POST", 401, resp.statusCode());
    }
    
    private void testUnauthorizedSseStream() {
        HttpResponse<String> resp = getMcp(null, null);
        notifyUnauthorizedAttempt("/mcp GET", 401, resp.statusCode());
    }
    
    // ======================== Phase 2: OAuth Discovery ========================
    
    private void discoverProtectedResourceMetadata() {
        // OAuth discovery uses host root, not full baseUrl path
        String hostRoot = getHostRoot();
        String path = "/.well-known/oauth-protected-resource/mcp";
        HttpResponse<String> resp = get(hostRoot + path);
        try {
            JsonNode metadata = JSON.readTree(resp.body());
            notifyOAuthMetadataDiscovered(path, metadata);
        } catch (Exception e) {
            notifyError("Failed to parse protected resource metadata", e);
        }
    }

    private void discoverAuthorizationServerMetadata() {
        // OAuth discovery uses host root, not full baseUrl path
        String hostRoot = getHostRoot();
        String path = "/.well-known/oauth-authorization-server";
        HttpResponse<String> resp = get(hostRoot + path);
        try {
            JsonNode metadata = JSON.readTree(resp.body());
            notifyOAuthMetadataDiscovered(path, metadata);
        } catch (Exception e) {
            notifyError("Failed to parse authorization server metadata", e);
        }
    }
    
    // ======================== Phase 3: OAuth Authorization Flow ========================
    
    private String performAuthorizationRequest() {
        this.codeVerifier = generateCodeVerifier();
        String challenge = generateCodeChallenge(codeVerifier);
        String state = generateState();
        
        notifyPkceGenerated(codeVerifier, challenge);
        
        String authUrl = buildAuthorizationUrl(challenge, state);
        HttpResponse<String> resp = get(authUrl);
        
        String code = extractAuthorizationCode(resp, state);
        notifyAuthorizationCodeReceived(code);
        
        // Store verifier for token exchange
        return code;
    }
    
    private void exchangeCodeForToken(String authCode) {
        String body = buildTokenRequestBody(authCode, this.codeVerifier);
        
        HttpResponse<String> resp = postForm(getHostRoot() + "/token", body);
        
        extractTokens(resp);
        notifyTokensReceived(accessToken, refreshToken);
    }
    
    // ======================== Phase 4: MCP Operations ========================
    
    private void initializeMcpSession() {
        String body = createInitializeRequest();
        HttpResponse<String> resp = postMcp(body, accessToken, null);
        
        extractSessionInfo(resp);
        notifySessionEstablished(sessionId, protocolVersion);
    }
    
    private void sendInitializedNotification() {
        String body = createInitializedNotification();
        postMcp(body, accessToken, sessionId);
        // No response expected (notification)
    }
    
    private void listAvailableTools() {
        String body = createToolsListRequest();
        HttpResponse<String> resp = postMcp(body, accessToken, sessionId);
        
        try {
            JsonNode data = JSON.readTree(resp.body());
            JsonNode toolsArray = data.path("result").path("tools");
            List<String> toolNames = new ArrayList<>();
            if (toolsArray.isArray()) {
                for (JsonNode tool : toolsArray) {
                    toolNames.add(tool.path("name").asText());
                }
            }
            notifyToolsDiscovered(toolNames);
        } catch (Exception e) {
            notifyError("Failed to parse tools list", e);
        }
    }
    
    private void callEchoTool() {
        String body = createEchoToolCall();
        HttpResponse<String> resp = postMcp(body, accessToken, sessionId);
        
        try {
            JsonNode request = JSON.readTree(body);
            JsonNode arguments = request.path("params").path("arguments");
            JsonNode response = JSON.readTree(resp.body());
            JsonNode result = response.path("result");
            notifyToolCalled("echo", arguments, result);
        } catch (Exception e) {
            notifyError("Failed to parse tool call result", e);
        }
    }
    
    private void openSseStream() {
        sseThread = new Thread(() -> {
            try {
                HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/mcp"))
                    .header("Accept", "text/event-stream")
                    .header("Cache-Control", "no-store")
                    .GET();

                Map<String, String> headers = new LinkedHashMap<>();
                headers.put("Accept", "text/event-stream");
                headers.put("Cache-Control", "no-store");

                if (accessToken != null) {
                    builder.header("Authorization", "Bearer " + accessToken);
                    headers.put("Authorization", "Bearer " + accessToken);
                }
                if (sessionId != null) {
                    builder.header("Mcp-session-id", sessionId);
                    headers.put("Mcp-session-id", sessionId);
                }
                if (protocolVersion != null) {
                    builder.header("Mcp-protocol-version", protocolVersion);
                    headers.put("Mcp-protocol-version", protocolVersion);
                }

                HttpRequest request = builder.build();
                logRequest("GET", baseUrl + "/mcp", null, headers);

                // Use InputStream handler - doesn't wait for completion
                HttpResponse<InputStream> response = HTTP.send(request,
                    HttpResponse.BodyHandlers.ofInputStream());

                logResponse(response.statusCode(), response.headers().map(), "(SSE stream)");

                if (response.statusCode() == 200) {
                    sseConnected = true;
                    log.info("SSE stream opened (status 200)");
                    notifySseStreamOpened();

                    // Read stream until interrupted or closed
                    InputStream is = response.body();
                    byte[] buffer = new byte[1024];
                    while (!Thread.currentThread().isInterrupted()) {
                        int read = is.read(buffer);
                        if (read == -1) break;
                        // Could log SSE events here if needed
                    }
                } else {
                    log.error("SSE stream failed: {}", response.statusCode());
                }
            } catch (Exception e) {
                if (!Thread.currentThread().isInterrupted()) {
                    log.error("SSE stream error", e);
                }
            }
        }, "SSE-Reader");
        sseThread.start();

        // Wait briefly for connection to establish
        try { Thread.sleep(500); } catch (InterruptedException e) { }

        if (!sseConnected) {
            throw new RuntimeException("SSE stream failed to connect");
        }
    }

    private void closeSseStream() {
        if (sseThread != null && sseThread.isAlive()) {
            sseThread.interrupt();
            try { sseThread.join(1000); } catch (InterruptedException e) { }
            log.info("SSE stream closed");
        }
    }
    
    // ======================== HTTP Methods ========================
    
    private HttpResponse<String> get(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build();
            
            logRequest("GET", url, null, Map.of("Accept", "application/json"));
            
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            
            logResponse(response.statusCode(), response.headers().map(), response.body());
            
            return response;
            
        } catch (Exception e) {
            log.error("GET request failed: {}", url, e);
            throw new RuntimeException(e);
        }
    }
    
    private HttpResponse<String> postMcp(String jsonBody, String bearerToken, String session) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/mcp"))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody));
            
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Content-Type", "application/json");
            headers.put("Accept", "application/json");
            
            if (bearerToken != null) {
                builder.header("Authorization", "Bearer " + bearerToken);
                headers.put("Authorization", "Bearer " + bearerToken);
            }
            
            if (session != null) {
                builder.header("Mcp-session-id", session);
                headers.put("Mcp-session-id", session);
            }
            
            if (protocolVersion != null) {
                builder.header("Mcp-protocol-version", protocolVersion);
                headers.put("Mcp-protocol-version", protocolVersion);
            }
            
            HttpRequest request = builder.build();
            
            logRequest("POST", baseUrl + "/mcp", jsonBody, headers);
            
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            
            logResponse(response.statusCode(), response.headers().map(), response.body());
            
            return response;
            
        } catch (Exception e) {
            log.error("POST /mcp failed", e);
            throw new RuntimeException(e);
        }
    }
    
    private HttpResponse<String> getMcp(String bearerToken, String session) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/mcp"))
                    .header("Accept", "text/event-stream")
                    .header("Cache-Control", "no-store")
                    .timeout(Duration.ofSeconds(10))
                    .GET();
            
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Accept", "text/event-stream");
            headers.put("Cache-Control", "no-store");
            
            if (bearerToken != null) {
                builder.header("Authorization", "Bearer " + bearerToken);
                headers.put("Authorization", "Bearer " + bearerToken);
            }
            
            if (session != null) {
                builder.header("Mcp-session-id", session);
                headers.put("Mcp-session-id", session);
            }
            
            if (protocolVersion != null) {
                builder.header("Mcp-protocol-version", protocolVersion);
                headers.put("Mcp-protocol-version", protocolVersion);
            }
            
            HttpRequest request = builder.build();
            
            logRequest("GET", baseUrl + "/mcp", null, headers);
            
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            
            logResponse(response.statusCode(), response.headers().map(), response.body());
            
            return response;
            
        } catch (Exception e) {
            log.error("GET /mcp failed", e);
            throw new RuntimeException(e);
        }
    }
    
    private HttpResponse<String> postForm(String url, String formBody) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(formBody))
                    .build();
            
            logRequest("POST", url, formBody, Map.of("Content-Type", "application/x-www-form-urlencoded"));
            
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            
            logResponse(response.statusCode(), response.headers().map(), response.body());
            
            return response;
            
        } catch (Exception e) {
            log.error("POST form failed: {}", url, e);
            throw new RuntimeException(e);
        }
    }
    
    // ======================== Logging (Exact Format as Server) ========================
    
    private void logRequest(String method, String url, String body, Map<String, String> headers) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n========== HTTP REQUEST ==========\n");
        sb.append(method).append(" ").append(url).append("\n");
        sb.append("--- Headers ---\n");
        headers.forEach((k, v) -> sb.append("  ").append(k).append(": ").append(v).append("\n"));
        if (body != null && !body.isEmpty()) {
            sb.append("--- Body ---\n");
            sb.append(formatJsonForLog(body)).append("\n");
        }
        sb.append("==================================");
        log.trace("{}", sb);
        
        // Notify listener
        notifyHttpRequest(method, url, headers, body);
    }
    
    private void logResponse(int status, Map<String, List<String>> headers, String body) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n========== HTTP RESPONSE ==========\n");
        sb.append("Status: ").append(status).append("\n");
        sb.append("--- Headers ---\n");
        headers.forEach((k, v) -> sb.append("  ").append(k).append(": ").append(String.join(", ", v)).append("\n"));
        if (body != null && !body.isEmpty()) {
            sb.append("--- Body ---\n");
            sb.append(formatJsonForLog(body)).append("\n");
        }
        sb.append("===================================");
        log.trace("{}", sb);
        
        // Notify listener
        notifyHttpResponse(status, headers, body);
    }
    
    private String formatJsonForLog(String json) {
        if (json == null) return "";
        try {
            Object obj = JSON.readValue(json, Object.class);
            return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        } catch (Exception e) {
            return json;
        }
    }
    
    // ======================== Request Body Builders ========================
    
    private String createInitializeRequest() {
        return """
            {
              "method" : "initialize",
              "params" : {
                "protocolVersion" : "2025-11-25",
                "capabilities" : { },
                "clientInfo" : {
                  "name" : "MCP-Inspector",
                  "version" : "1.0.0"
                }
              },
              "jsonrpc" : "2.0",
              "id" : 0
            }
            """;
    }
    
    private String createInitializedNotification() {
        return """
            {
              "method" : "notifications/initialized",
              "jsonrpc" : "2.0"
            }
            """;
    }
    
    private String createToolsListRequest() {
        return """
            {
              "method" : "tools/list",
              "jsonrpc" : "2.0",
              "id" : 1
            }
            """;
    }
    
    private String createEchoToolCall() {
        return """
            {
              "method" : "tools/call",
              "params" : {
                "name" : "echo",
                "arguments" : {
                  "message" : "Hello from MCP Inspector!"
                }
              },
              "jsonrpc" : "2.0",
              "id" : 2
            }
            """;
    }
    
    // ======================== OAuth Utilities ========================
    
    private String generateCodeVerifier() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    
    private String generateCodeChallenge(String verifier) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
    
    private String generateState() {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    
    private String buildAuthorizationUrl(String challenge, String state) {
        // OAuth endpoints are at host root per MCP spec
        String redirectUri = "http://localhost:3000/callback";
        return String.format("%s/authorize?response_type=code&client_id=%s&redirect_uri=%s&state=%s&code_challenge=%s&code_challenge_method=S256&scope=%s",
                getHostRoot(),
                urlEncode(clientId),
                urlEncode(redirectUri),
                urlEncode(state),
                urlEncode(challenge),
                urlEncode("mcp:tools"));
    }
    
    private String buildTokenRequestBody(String authCode, String verifier) {
        String redirectUri = "http://localhost:3000/callback";
        return String.format("grant_type=authorization_code&code=%s&redirect_uri=%s&client_id=%s&client_secret=%s&code_verifier=%s",
                urlEncode(authCode),
                urlEncode(redirectUri),
                urlEncode(clientId),
                urlEncode(clientSecret),
                urlEncode(verifier));
    }
    
    private String urlEncode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
    
    // ======================== Response Extractors ========================
    
    private String extractAuthorizationCode(HttpResponse<String> resp, String expectedState) {
        // Check for 302/303 redirect
        if (resp.statusCode() >= 300 && resp.statusCode() < 400) {
            String location = resp.headers().firstValue("Location").orElse(null);
            if (location != null) {
                int queryStart = location.indexOf('?');
                if (queryStart > 0) {
                    String query = location.substring(queryStart + 1);
                    Map<String, String> params = parseQuery(query);
                    if (expectedState.equals(params.get("state"))) {
                        return params.get("code");
                    }
                }
            }
        }
        throw new RuntimeException("Failed to extract authorization code");
    }
    
    private void extractTokens(HttpResponse<String> resp) {
        try {
            JsonNode data = JSON.readTree(resp.body());
            this.accessToken = data.get("access_token").asText();
            if (data.has("refresh_token")) {
                this.refreshToken = data.get("refresh_token").asText();
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to extract tokens", e);
        }
    }
    
    private void extractSessionInfo(HttpResponse<String> resp) {
        // Extract session ID from header
        this.sessionId = resp.headers().firstValue("Mcp-session-id").orElse(null);
        
        // Extract protocol version from response body
        try {
            JsonNode data = JSON.readTree(resp.body());
            this.protocolVersion = data.path("result").path("protocolVersion").asText();
        } catch (Exception e) {
            throw new RuntimeException("Failed to extract session info", e);
        }
    }
    
    private Map<String, String> parseQuery(String query) {
        Map<String, String> result = new HashMap<>();
        for (String param : query.split("&")) {
            String[] pair = param.split("=", 2);
            if (pair.length == 2) {
                result.put(pair[0], pair[1]);
            }
        }
        return result;
    }
    
    // ======================== Flow Event Listener Interface ========================
    
    /**
     * Listener for MCP inspector flow events.
     * All methods have default implementations - implement only what you need.
     * 
     * <p>Event sequence: lifecycle → phases → HTTP → semantic events
     * <p>Phases: (1) Unauthorized, (2) OAuth Discovery, (3) Authorization, (4) MCP Operations
     */
    public interface InspectorFlowListener {
        
        // Flow lifecycle
        default void onInspectionStarted(String baseUrl) {}
        default void onInspectionCompleted(boolean success) {}
        default void onInspectionFailed(String phase, Exception error) {}
        
        // Phase transitions
        default void onPhaseStarted(int phaseNumber, String phaseName) {}
        default void onPhaseCompleted(int phaseNumber, String phaseName) {}
        
        // HTTP exchanges (raw)
        default void onHttpRequest(String method, String url, Map<String, String> headers, String body) {}
        default void onHttpResponse(int statusCode, Map<String, List<String>> headers, String body) {}
        
        // Phase 1: Unauthorized attempts
        default void onUnauthorizedAttempt(String endpoint, int expectedStatus, int actualStatus) {}
        
        // Phase 2: OAuth discovery
        default void onOAuthMetadataDiscovered(String endpoint, JsonNode metadata) {}
        
        // Phase 3: Authorization flow
        default void onPkceGenerated(String verifier, String challenge) {}
        default void onAuthorizationCodeReceived(String code) {}
        default void onTokensReceived(String accessToken, String refreshToken) {}
        
        // Phase 4: MCP operations
        default void onSessionEstablished(String sessionId, String protocolVersion) {}
        default void onToolsDiscovered(List<String> toolNames) {}
        default void onToolCalled(String toolName, JsonNode arguments, JsonNode result) {}
        default void onSseStreamOpened() {}
        default void onSseEvent(String eventType, String data) {}
        
        // Warnings/errors
        default void onWarning(String message) {}
        default void onError(String message, Exception error) {}
    }
    
    // ======================== Event Notification Helpers ========================
    
    private void notifyInspectionStarted() {
        if (flowListener != null) {
            flowListener.onInspectionStarted(baseUrl);
        }
    }
    
    private void notifyInspectionCompleted(boolean success) {
        if (flowListener != null) {
            flowListener.onInspectionCompleted(success);
        }
    }
    
    private void notifyInspectionFailed(String phase, Exception error) {
        if (flowListener != null) {
            flowListener.onInspectionFailed(phase, error);
        }
    }
    
    private void notifyPhaseStarted(int phaseNumber, String phaseName) {
        if (flowListener != null) {
            flowListener.onPhaseStarted(phaseNumber, phaseName);
        }
    }
    
    private void notifyPhaseCompleted(int phaseNumber, String phaseName) {
        if (flowListener != null) {
            flowListener.onPhaseCompleted(phaseNumber, phaseName);
        }
    }
    
    private void notifyHttpRequest(String method, String url, Map<String, String> headers, String body) {
        if (flowListener != null) {
            flowListener.onHttpRequest(method, url, headers, body);
        }
    }
    
    private void notifyHttpResponse(int statusCode, Map<String, List<String>> headers, String body) {
        if (flowListener != null) {
            flowListener.onHttpResponse(statusCode, headers, body);
        }
    }
    
    private void notifyUnauthorizedAttempt(String endpoint, int expectedStatus, int actualStatus) {
        if (flowListener != null) {
            flowListener.onUnauthorizedAttempt(endpoint, expectedStatus, actualStatus);
        }
    }
    
    private void notifyOAuthMetadataDiscovered(String endpoint, JsonNode metadata) {
        if (flowListener != null) {
            flowListener.onOAuthMetadataDiscovered(endpoint, metadata);
        }
    }
    
    private void notifyPkceGenerated(String verifier, String challenge) {
        if (flowListener != null) {
            flowListener.onPkceGenerated(verifier, challenge);
        }
    }
    
    private void notifyAuthorizationCodeReceived(String code) {
        if (flowListener != null) {
            flowListener.onAuthorizationCodeReceived(code);
        }
    }
    
    private void notifyTokensReceived(String accessToken, String refreshToken) {
        if (flowListener != null) {
            flowListener.onTokensReceived(accessToken, refreshToken);
        }
    }
    
    private void notifySessionEstablished(String sessionId, String protocolVersion) {
        if (flowListener != null) {
            flowListener.onSessionEstablished(sessionId, protocolVersion);
        }
    }
    
    private void notifyToolsDiscovered(List<String> toolNames) {
        if (flowListener != null) {
            flowListener.onToolsDiscovered(toolNames);
        }
    }
    
    private void notifyToolCalled(String toolName, JsonNode arguments, JsonNode result) {
        if (flowListener != null) {
            flowListener.onToolCalled(toolName, arguments, result);
        }
    }
    
    private void notifySseStreamOpened() {
        if (flowListener != null) {
            flowListener.onSseStreamOpened();
        }
    }
    
    private void notifyWarning(String message) {
        if (flowListener != null) {
            flowListener.onWarning(message);
        }
    }
    
    private void notifyError(String message, Exception error) {
        if (flowListener != null) {
            flowListener.onError(message, error);
        }
    }
    
    // ======================== Main Entry Point ========================
    
    public static void main(String[] args) {
        // Default arguments for quick testing
        String baseUrl = args.length > 0 ? args[0] : "https://sodol.org";
        String clientId = args.length > 1 ? args[1] : "ds";
        String clientSecret = args.length > 2 ? args[2] : "sdfhgdgfhdf";
        
        log.info("MCP Inspector starting with baseUrl: {}", baseUrl);
        
        MCP_Inspector_CLI inspector = new MCP_Inspector_CLI(baseUrl, clientId, clientSecret);
        inspector.inspectServer();
    }
}
