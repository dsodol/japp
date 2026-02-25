package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.dscw.mcp.tools.EchoTool;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadFactory;

/**
 * MCP Server that acts as a proxy for backend servers.
 * <p>
 * Proxy servers:
 * <ul>
 *   <li>Accept backend registrations at {@code /_register}</li>
 *   <li>Cache tool schemas from backends</li>
 *   <li>Forward tool calls to backends</li>
 *   <li>Run health checks on backends</li>
 *   <li>Have OAuth enabled for client authentication</li>
 * </ul>
 *
 * @see McpServerStandalone for standalone mode
 * @see McpServerBackend for backend mode
 */
public class McpServerProxy extends McpServerStandalone<McpProxySettingsCfg> {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();
    private final Path configDirectory;
    private final String registrationsFileName;

    private ProxyRegistrationStore registrationStore;
    private final Map<String, String> backendHealth = new ConcurrentHashMap<>();
    private McpHealthChecker healthChecker;
    private McpHttpLoggingService proxyLoggingService;

    /**
     * Constructor without ThreadFactory — uses default.
     * For standalone/CLI servers.
     *
     * @param configDirectory Directory for config files, or null for in-memory mode
     * @param registrationsFileName Filename for proxy registrations (e.g., "mayak_proxy_registrations.json")
     * @param oauthTokenFileName Filename for OAuth tokens (e.g., "mayak_oauth_tokens.json")
     */
    public McpServerProxy(McpProxySettingsCfg settings, String serverName, String serverVersion,
                          String instructions, Path configDirectory,
                          String registrationsFileName, String oauthTokenFileName) {
        super(settings, serverName, serverVersion, instructions, configDirectory, oauthTokenFileName, null);
        this.configDirectory = configDirectory;
        this.registrationsFileName = registrationsFileName;
        this.proxyLoggingService = new McpHttpLoggingService(serverName);
        initProxy();
    }

    /**
     * Constructor with explicit ThreadFactory.
     * For UI-hosted servers that want DSThread tracking.
     *
     * @param configDirectory Directory for config files, or null for in-memory mode
     * @param registrationsFileName Filename for proxy registrations (e.g., "mayak_proxy_registrations.json")
     * @param oauthTokenFileName Filename for OAuth tokens (e.g., "mayak_oauth_tokens.json")
     */
    public McpServerProxy(McpProxySettingsCfg settings, String serverName, String serverVersion,
                          String instructions, Path configDirectory,
                          String registrationsFileName, String oauthTokenFileName,
                          ThreadFactory threadFactory) {
        super(settings, serverName, serverVersion, instructions, configDirectory, oauthTokenFileName, threadFactory);
        this.configDirectory = configDirectory;
        this.registrationsFileName = registrationsFileName;
        this.proxyLoggingService = new McpHttpLoggingService(serverName);
        initProxy();
    }

    /**
     * Shared proxy initialization.
     */
    private void initProxy() {
        // Initialize proxy mode
        initProxyMode();
        loadPersistedRegistrations();

        // Register /_register endpoint (deferred until start())
        registerEndpoint("/_register", this::handleRegistration);

        // Explicitly create default context for proxy diagnostics
        McpContext defaultCtx = getOrCreateContext("");
        defaultCtx.addTool(EchoTool::new, EchoTool.schema());

        // Explicitly create test context
        McpContext testCtx = getOrCreateContext("test");
        testCtx.addTool(EchoTool::new,EchoTool.schema());
    }

    @Override
    public void start() throws IOException {
        super.start();
        startHealthChecker();
    }

    @Override
    public void stop() {
        if (healthChecker != null) {
            healthChecker.stop();
        }
        super.stop();
    }

    /**
     * Get backend health status.
     * Returns unmodifiable view for external callers.
     */
    public Map<String, String> getBackendHealth() {
        return Collections.unmodifiableMap(backendHealth);
    }

    /**
     * Get registration store for external access.
     */
    public ProxyRegistrationStore getRegistrationStore() {
        return registrationStore;
    }

    // ======================== Proxy Mode Initialization ========================

    private void initProxyMode() {
        registrationStore = new ProxyRegistrationStore(configDirectory, registrationsFileName);
    }

    /**
     * Create proxy contexts and forwarding tools for a backend registration.
     *
     * @return total number of tools registered
     */
    private int createForwardingContexts(String backendName, String address,
                                          List<ProxyRegistrationStore.ContextData> contexts) {
        int totalTools = 0;

        for (var ctxData : contexts) {
            // Proxy context: /{backendName}/mcp or /{backendName}/{ctxName}/mcp
            String proxyCtxName = ctxData.name().isEmpty()
                ? backendName
                : backendName + "/" + ctxData.name();

            McpContext proxyCtx = getOrCreateContext(proxyCtxName);
            proxyCtx.clearTools();

            // Backend path for forwarding
            String backendCtxPath = ctxData.name().isEmpty()
                ? "/mcp"
                : "/" + ctxData.name() + "/mcp";

            // Backend file endpoint prefix
            String backendFilePrefix = ctxData.name().isEmpty()
                ? ""
                : "/" + ctxData.name();

            // Check if THIS context has file transfer tools
            boolean ctxHasFileTransfer = false;

            for (var schemaData : ctxData.tools()) {
                ToolSchema schema = schemaData.toToolSchema();
                proxyCtx.addTool(
                    () -> new ForwardingTool(address, backendCtxPath, schema.name(), httpClient),
                    schema
                );
                totalTools++;

                // Check if this is a file transfer tool
                if ("get_file_download_url".equals(schema.name()) || "get_file_upload_url".equals(schema.name())) {
                    ctxHasFileTransfer = true;
                    log.debug("[{}] Found file transfer tool '{}' in context '{}'",
                        getServerName(), schema.name(), ctxData.name());
                }
            }

            // Register file forwarding endpoints for THIS context if it has file transfer
            log.debug("[{}] Context '{}' hasFileTransfer={}, tools={}",
                getServerName(), ctxData.name(), ctxHasFileTransfer, ctxData.tools().size());
            if (ctxHasFileTransfer) {
                registerFileForwarding(backendName, ctxData.name(), address, backendFilePrefix);
            }
        }

        return totalTools;
    }

    /**
     * Register HTTP endpoints to forward file download/upload requests to backend.
     * Handles re-registration by removing old contexts first.
     * Works both before start() (deferred) and at runtime (immediate).
     *
     * @param backendName Backend name (e.g., "alpha")
     * @param contextName Context name ("" for default, "redaktor" for named context)
     * @param backendAddress Backend host:port
     * @param backendFilePrefix Backend's file endpoint prefix (e.g., "", "/redaktor")
     */
    private void registerFileForwarding(String backendName, String contextName,
                                         String backendAddress, String backendFilePrefix) {
        // Proxy path includes context if non-empty
        String proxyPrefix = contextName.isEmpty()
            ? "/" + backendName
            : "/" + backendName + "/" + contextName;

        String downloadPath = proxyPrefix + "/file/download";
        String uploadPath = proxyPrefix + "/file/upload";

        // Remove old contexts if they exist (for re-registration)
        removeEndpoint(downloadPath);
        removeEndpoint(uploadPath);

        // Register new endpoints
        registerEndpoint(downloadPath, ex -> forwardFileRequest(ex, backendAddress, backendFilePrefix, "download"));
        registerEndpoint(uploadPath, ex -> forwardFileRequest(ex, backendAddress, backendFilePrefix, "upload"));

        log.debug("[{}] Registered file forwarding: {} -> backend {} prefix '{}'",
            getServerName(), proxyPrefix, backendAddress, backendFilePrefix);
    }

    /**
     * Forward a file request to backend.
     */
    private void forwardFileRequest(HttpExchange ex, String backendAddress, String backendFilePrefix,
                                     String operation) throws IOException {
        String requestPath = ex.getRequestURI().getPath();
        log.debug("[{}] forwardFileRequest: path={}, method={}, operation={}, backendPrefix='{}'",
            getServerName(), requestPath, ex.getRequestMethod(), operation, backendFilePrefix);

        // Handle CORS preflight locally (no need to forward to backend)
        if ("OPTIONS".equals(ex.getRequestMethod())) {
            ex.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            ex.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, HEAD, POST, OPTIONS");
            ex.getResponseHeaders().add("Access-Control-Allow-Headers", "*");
            ex.sendResponseHeaders(200, -1);
            ex.close();
            return;
        }

        try {
            // Build backend URL: http://localhost:port/[prefix]/file/{operation}/{token}?path=...
            String token = requestPath.substring(requestPath.lastIndexOf('/') + 1);
            String query = ex.getRequestURI().getQuery();

            String backendUrl = "http://" + backendAddress + backendFilePrefix + "/file/" + operation + "/" + token;
            if (query != null) {
                backendUrl += "?" + query;
            }
            log.debug("[{}] Forwarding to backend: {}", getServerName(), backendUrl);

            HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .uri(URI.create(backendUrl))
                .timeout(Duration.ofSeconds(30));

            // Forward method and body
            if ("GET".equals(ex.getRequestMethod())) {
                reqBuilder.GET();
            } else if ("HEAD".equals(ex.getRequestMethod())) {
                reqBuilder.method("HEAD", HttpRequest.BodyPublishers.noBody());
            } else if ("POST".equals(ex.getRequestMethod())) {
                byte[] body = ex.getRequestBody().readAllBytes();
                reqBuilder.POST(HttpRequest.BodyPublishers.ofByteArray(body));
            } else {
                ex.sendResponseHeaders(405, -1);
                ex.close();
                return;
            }

            HttpResponse<byte[]> response = httpClient.send(reqBuilder.build(),
                HttpResponse.BodyHandlers.ofByteArray());
            log.debug("[{}] Backend response: status={}, bodyLen={}",
                getServerName(), response.statusCode(), response.body().length);

            // Forward response headers
            response.headers().map().forEach((key, values) -> {
                if (!key.equalsIgnoreCase("transfer-encoding")) {
                    for (String value : values) {
                        ex.getResponseHeaders().add(key, value);
                    }
                }
            });

            // Forward response
            byte[] responseBody = response.body();
            ex.sendResponseHeaders(response.statusCode(), responseBody.length > 0 ? responseBody.length : -1);
            if (responseBody.length > 0) {
                ex.getResponseBody().write(responseBody);
            }
            ex.close();

        } catch (Exception e) {
            log.warn("[{}] File forwarding error: {}", getServerName(), e.getMessage());
            ex.sendResponseHeaders(502, -1);
            ex.close();
        }
    }

    private void loadPersistedRegistrations() {
        if (registrationStore == null) return;

        var registrations = registrationStore.load();

        for (var entry : registrations.entrySet()) {
            String backendName = entry.getKey();
            var reg = entry.getValue();

            int totalTools = createForwardingContexts(backendName, reg.address(), reg.contexts());
            backendHealth.put(backendName, "UNKNOWN");

            log.info("[{}] Restored backend '{}' with {} contexts, {} tools",
                getServerName(), backendName, reg.contexts().size(), totalTools);
        }
    }

    private void startHealthChecker() {
        healthChecker = new McpHealthChecker(
            getServerName(), httpClient,
            registrationStore,
            backendHealth,
            threadFactory
        );
        healthChecker.start();
    }

    // ======================== Registration Handler ========================

    private void handleRegistration(HttpExchange ex) throws IOException {
        if (!"POST".equals(ex.getRequestMethod())) {
            ex.sendResponseHeaders(405, -1);
            ex.close();
            return;
        }

        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        proxyLoggingService.logRequest(ex, body);

        // Validate Bearer token
        String expectedSecret = getSettings().getRegistrationSecret();
        if (expectedSecret != null && !expectedSecret.isEmpty()) {
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            if (auth == null || !auth.equals("Bearer " + expectedSecret)) {
                log.warn("[{}] Registration rejected: invalid secret", getServerName());
                proxyLoggingService.logResponse(ex, 401, null);
                ex.sendResponseHeaders(401, -1);
                ex.close();
                return;
            }
        }

        try {
            JsonNode json = JSON.readTree(body);
            String backendName = json.has("name") ? json.get("name").asText() : null;
            String claimedAddress = json.has("address") ? json.get("address").asText() : null;
            JsonNode contextsNode = json.get("contexts");

            if (backendName == null || claimedAddress == null) {
                sendJson(ex, 400, Map.of("error", "name and address required"));
                return;
            }

            // Extract real IP from connection, combine with port from claimed address
            String realIp = ex.getRemoteAddress().getAddress().getHostAddress();
            String port = claimedAddress.contains(":")
                ? claimedAddress.substring(claimedAddress.indexOf(':') + 1)
                : claimedAddress;
            String address = realIp + ":" + port;
            log.info("[{}] Backend '{}' connecting from {} (claimed: {})",
                getServerName(), backendName, address, claimedAddress);

            // Parse contexts array
            List<ProxyRegistrationStore.ContextData> contextDataList = new ArrayList<>();
            if (contextsNode != null && contextsNode.isArray()) {
                for (JsonNode ctxNode : contextsNode) {
                    String ctxName = ctxNode.has("name") ? ctxNode.get("name").asText() : "";
                    JsonNode toolsNode = ctxNode.get("tools");

                    List<ProxyRegistrationStore.ToolSchemaData> toolSchemas = new ArrayList<>();
                    if (toolsNode != null && toolsNode.isArray()) {
                        for (JsonNode toolNode : toolsNode) {
                            String toolName = toolNode.has("name") ? toolNode.get("name").asText() : null;
                            String toolDesc = toolNode.has("description") ? toolNode.get("description").asText() : "";
                            JsonNode inputSchema = toolNode.get("inputSchema");
                            if (toolName != null && inputSchema != null) {
                                toolSchemas.add(new ProxyRegistrationStore.ToolSchemaData(toolName, toolDesc, inputSchema));
                            }
                        }
                    }
                    contextDataList.add(new ProxyRegistrationStore.ContextData(ctxName, toolSchemas));
                }
            }

            // Create forwarding contexts
            int totalTools = createForwardingContexts(backendName, address, contextDataList);

            // Persist registration
            var registration = new ProxyRegistrationStore.Registration(
                backendName, address, contextDataList, Instant.now()
            );
            registrationStore.save(backendName, registration);

            // Mark as healthy initially
            backendHealth.put(backendName, "HEALTHY");

            log.info("[{}] Backend '{}' registered at {} with {} contexts, {} tools",
                getServerName(), backendName, address, contextDataList.size(), totalTools);

            // External URL includes backend name so file transfer URLs are correct
            String backendExternalUrl = getSettings().getExternalUrl() + "/" + backendName;

            sendJson(ex, 200, Map.of(
                "status", "registered",
                "contexts_count", contextDataList.size(),
                "tools_count", totalTools,
                "external_url", backendExternalUrl
            ));

        } catch (Exception e) {
            log.error("[{}] Registration error: {}", getServerName(), e.getMessage(), e);
            sendJson(ex, 500, Map.of("error", e.getMessage()));
        }
    }

    private void sendJson(HttpExchange ex, int status, Object obj) throws IOException {
        String jsonStr = JSON.writeValueAsString(obj);
        byte[] bytes = jsonStr.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        proxyLoggingService.logResponse(ex, status, jsonStr);
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
        proxyLoggingService.notifyListener(ex, status, "OK", jsonStr);
    }
}
