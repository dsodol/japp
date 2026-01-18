package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Handles MCP protocol endpoints (initialize, tools/list, tools/call, etc.).
 */
public class McpEndpointHandler {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Supported MCP protocol versions (ordered newest to oldest for fallback). */
    private static final Set<String> SUPPORTED_VERSIONS = Set.of("2024-11-05", "2025-03-26", "2025-06-18", "2025-11-25");
    private static final String DEFAULT_VERSION = "2024-11-05";  // Safest fallback

    private final McpServerStandalone<?> server;
    private final String serverName;
    private final String serverVersion;
    private final String instructions;
    private final McpOAuthHandler oauthHandler;
    private final McpHttpLoggingService loggingService;
    private final McpSettingsCfg settings;

    private McpEventListener eventListener;

    public McpEndpointHandler(McpServerStandalone<?> server, String serverName, String serverVersion,
                              String instructions,
                              McpOAuthHandler oauthHandler,
                              McpHttpLoggingService loggingService,
                              McpSettingsCfg settings) {
        this.server = server;
        this.serverName = serverName;
        this.serverVersion = serverVersion;
        this.instructions = instructions;
        this.oauthHandler = oauthHandler;
        this.loggingService = loggingService;
        this.settings = settings;
    }

    public void setEventListener(McpEventListener listener) {
        this.eventListener = listener;
    }

    // ======================== Transport-Independent Protocol Methods ========================

    /**
     * Process initialize request. Returns protocol info with version negotiation.
     * <p>
     * Per MCP spec: If the server supports the client's requested protocol version,
     * it MUST respond with the same version. Otherwise, it responds with a version it supports.
     *
     * @param params Client's initialize params (may be null)
     */
    public Map<String, Object> processInitialize(JsonNode params) {
        // Extract client's requested version
        String clientVersion = (params != null) ? params.path("protocolVersion").asText("") : "";

        // Version negotiation: echo client version if supported, else use default
        String responseVersion = SUPPORTED_VERSIONS.contains(clientVersion)
            ? clientVersion
            : DEFAULT_VERSION;

        // Log client info for debugging
        if (params != null && params.has("clientInfo")) {
            JsonNode clientInfo = params.get("clientInfo");
            log.info("MCP client: {} v{} (requested protocol {})",
                clientInfo.path("name").asText("unknown"),
                clientInfo.path("version").asText("?"),
                clientVersion);
        }
        log.info("MCP protocol version: {} -> {}", clientVersion, responseVersion);

        return Map.of(
            "protocolVersion", responseVersion,
            "serverInfo", Map.of("name", serverName, "version", serverVersion),
            "capabilities", Map.of("tools", Map.of("listChanged", true), "logging", Map.of()),
            "instructions", instructions
        );
    }

    /**
     * Process tools/list request. Returns tool schemas from context.
     */
    public Map<String, Object> processToolsList(McpContext ctx) {
        List<Map<String, Object>> tools = ctx.listTools().stream()
            .map(s -> Map.<String, Object>of(
                "name", s.name(),
                "description", s.description(),
                "inputSchema", s.inputSchema()
            ))
            .toList();
        return Map.of("tools", tools);
    }

    /**
     * Process tools/call request. Executes tool and returns result.
     */
    public Map<String, Object> processToolCall(McpContext ctx, String name, JsonNode args) {
        ToolResult result = ctx.callTool(name, args);
        if (result.success()) {
            return Map.of("content", List.of(Map.of("type", "text", "text", result.text())));
        } else {
            return Map.of("content", List.of(Map.of("type", "text", "text", result.text())), "isError", true);
        }
    }

    // ======================== HTTP Transport ========================

    /**
     * Handle an MCP request for a specific context.
     */
    public void handleMcpRequest(McpContext ctx, HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();

        // Read body first for logging (POST only)
        String body = "POST".equals(method)
            ? new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8) : null;

        // Log ALL requests before auth check
        loggingService.logRequest(ex, body);

        // Auth check
        if (server.isAuthEnabled()) {
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            if (auth == null || !auth.startsWith("Bearer ")) {
                send401(ex);
                return;
            }
            if (!oauthHandler.validateToken(auth.substring(7))) {
                send401(ex);
                return;
            }
        }

        switch (method) {
            case "POST" -> handlePost(ctx, ex, body);
            case "GET" -> handleGet(ex);
            case "DELETE" -> {
                loggingService.logResponse(ex, 200, null);
                ex.sendResponseHeaders(200, -1); ex.close();
            }
            default -> {
                loggingService.logResponse(ex, 405, null);
                ex.sendResponseHeaders(405, -1); ex.close();
            }
        }
    }

    private void handlePost(McpContext ctx, HttpExchange ex, String body) throws IOException {
        try {
            if (body == null || body.isEmpty()) { sendJsonRpcError(ex, 0, -32600, "Empty body"); return; }

            JsonNode node;
            try { node = McpServerStandalone.JSON.readTree(body); }
            catch (Exception e) {
                log.warn("[{}] JSON parse error: {}", serverName, e.getMessage());
                sendJsonRpcError(ex, 0, -32700, "Parse error: " + e.getMessage());
                return;
            }
            if (node.isArray()) node = node.get(0);

            Object id = node.has("id") ? (node.get("id").isNumber() ? node.get("id").asInt() : node.get("id").asText()) : 0;
            String methodName = node.has("method") ? node.get("method").asText() : "";
            JsonNode params = node.get("params");

            if (id.equals(0) && !node.has("id")) { ex.sendResponseHeaders(202, -1); ex.close(); return; }

            Object result = switch (methodName) {
                case "initialize" -> {
                    String sessionId = ctx.createSession();
                    ex.getResponseHeaders().add("Mcp-Session-Id", sessionId);
                    yield processInitialize(params);
                }
                case "ping" -> Map.of();
                case "tools/list" -> processToolsList(ctx);
                case "tools/call" -> handleToolCall(ctx, ex, params);
                default -> null;
            };

            if (result == null) {
                sendJsonRpcError(ex, id, -32601, "Method not found");
            } else {
                ctx.incrementRequestCount();
                sendJson(ex, 200, Map.of("jsonrpc", "2.0", "id", id, "result", result));
            }
        } catch (Exception e) {
            log.error("[{}] Error in handlePost: {}: {}", serverName, e.getClass().getName(), e.getMessage(), e);
            try {
                sendJsonRpcError(ex, 0, -32603, "Internal error: " + e.getMessage());
            } catch (Exception ignored) {}
        }
    }

    private Object handleToolCall(McpContext ctx, HttpExchange ex, JsonNode params) {
        String name = params.has("name") ? params.get("name").asText() : "";
        JsonNode args = params.has("arguments") ? params.get("arguments") : McpServerStandalone.JSON.createObjectNode();

        long startTime = System.currentTimeMillis();

        // Use transport-independent method
        Map<String, Object> result = processToolCall(ctx, name, args);

        // HTTP-specific: event listener for monitoring
        long duration = System.currentTimeMillis() - startTime;
        if (eventListener != null) {
            // Extract result text for listener
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> content = (List<Map<String, Object>>) result.get("content");
            String resultText = content != null && !content.isEmpty()
                ? (String) content.get(0).get("text") : "";
            eventListener.onToolCall(name, params.toString(), resultText, duration);
        }

        return result;
    }

    /**
     * Handle GET requests for backwards compatibility with HTTP+SSE transport (2024-11-05).
     *
     * <p>Older MCP clients may attempt GET to open a server-push stream. This handler
     * provides minimal compatibility by keeping the connection alive with periodic pings.
     * No protocol messages are sent — this exists only to prevent connection errors
     * from legacy clients.
     *
     * <p>For Streamable HTTP (2025-03-26), GET is optional and used only for server-initiated
     * messages. This server does not initiate messages to clients.
     *
     * @deprecated This endpoint exists for backwards compatibility only.
     *             Clients should use POST for all requests.
     */
    @Deprecated
    private void handleGet(HttpExchange ex) throws IOException {
        ex.getResponseHeaders().add("Content-Type", "text/event-stream");
        ex.getResponseHeaders().add("Cache-Control", "no-cache");
        loggingService.logResponse(ex, 200, "(SSE stream opened - legacy compatibility)");
        ex.sendResponseHeaders(200, 0);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(": connected\n\n".getBytes()); os.flush();
            for (int i = 0; i < 300; i++) { Thread.sleep(1000); os.write(": ping\n\n".getBytes()); os.flush(); }
        } catch (Exception ignored) {}
    }

    private void sendJson(HttpExchange ex, int status, Object obj) throws IOException {
        String jsonStr = McpServerStandalone.JSON.writeValueAsString(obj);
        byte[] bytes = jsonStr.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        loggingService.logResponse(ex, status, jsonStr);
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
        loggingService.notifyListener(ex, status, "OK", jsonStr);
    }

    private void sendJsonRpcError(HttpExchange ex, Object id, int code, String msg) throws IOException {
        sendJson(ex, 200, Map.of("jsonrpc", "2.0", "id", id, "error", Map.of("code", code, "message", msg)));
    }

    private void send401(HttpExchange ex) throws IOException {
        loggingService.logResponse(ex, 401, null);
        ex.sendResponseHeaders(401, -1);
        ex.close();
    }
}
