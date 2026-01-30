package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.lang.invoke.MethodHandles;
import java.util.Map;
import java.util.concurrent.ThreadFactory;

/**
 * MCP Server with stdio transport (JSON-RPC over stdin/stdout).
 * <p>
 * Extends McpServerBackend to inherit HTTP and proxy registration capabilities.
 * Enforces single-context model: one context created at construction, shared by both transports.
 * <p>
 * Usage:
 * <pre>
 * McpServerStdio server = new McpServerStdio(settings, "my-server", "1.0", "Instructions");
 * McpContext ctx = server.getContext("");
 * ctx.addTool(EchoTool::new, EchoTool.schema());
 * server.start();      // HTTP available
 * server.runStdio();   // Blocking stdio loop
 * </pre>
 */
public class McpServerStdio extends McpServerBackend {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private PrintStream stdioOut = System.out;
    private Runnable onEofCallback;
    private StdioToolCallListener toolCallListener;

    /**
     * Listener for stdio tool call events (name, duration, success).
     */
    public interface StdioToolCallListener {
        void onToolCall(String toolName, long durationMs, boolean success);
    }

    /**
     * Sets the output stream for stdio responses.
     * Default is System.out. Use this to redirect MCP output to a captured stream
     * when System.out has been redirected (e.g., in DevMcpGui).
     */
    public void setStdioOut(PrintStream stdioOut) {
        this.stdioOut = stdioOut;
    }

    /**
     * Sets a callback invoked when stdin EOF is detected (client disconnected).
     * Called from the stdio loop thread before runStdio() returns.
     */
    public void setOnEofCallback(Runnable onEofCallback) {
        this.onEofCallback = onEofCallback;
    }

    /**
     * Sets a listener notified after each tool call with name, duration, and success status.
     * Called from the stdio loop thread.
     */
    public void setToolCallListener(StdioToolCallListener toolCallListener) {
        this.toolCallListener = toolCallListener;
    }

    /**
     * Constructor without ThreadFactory — uses default.
     * For standalone/CLI servers.
     */
    public McpServerStdio(McpBackendSettingsCfg settings, String serverName,
                          String serverVersion, String instructions) {
        super(settings, serverName, serverVersion, instructions);
        super.getOrCreateContext("");  // Create the single context
    }

    /**
     * Constructor with explicit ThreadFactory.
     * For UI-hosted servers that want DSThread tracking.
     */
    public McpServerStdio(McpBackendSettingsCfg settings, String serverName,
                          String serverVersion, String instructions, ThreadFactory threadFactory) {
        super(settings, serverName, serverVersion, instructions, threadFactory);
        super.getOrCreateContext("");  // Create the single context
    }

    /**
     * Prevent creation of additional contexts.
     * McpServerStdio supports only one context, accessible via getContext("").
     */
    @Override
    public McpContext getOrCreateContext(String name) {
        throw new RuntimeException(
            "McpServerStdio supports only one context. Use getContext(\"\") to access it.");
    }

    /**
     * Run stdio message loop (blocking).
     * Reads JSON-RPC from stdin, writes responses to stdout.
     * Logs heartbeat every 10 seconds when idle.
     * Call after start() if you want both HTTP and stdio transports.
     */
    public void runStdio() {
        log.info("[{}] Starting stdio message loop", getServerName());
        log.trace("[{}] Listening on stdin...", getServerName());

        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        long lastHeartbeat = System.currentTimeMillis();

        while (true) {
            try {
                if (reader.ready()) {
                    String line = reader.readLine();
                    if (line == null) {
                        log.info("[{}] Stdio EOF received", getServerName());
                        break;
                    }
                    if (line.trim().isEmpty()) continue;

                    lastHeartbeat = System.currentTimeMillis();
                    log.trace("[{}] Stdio IN: {}", getServerName(), line);

                    try {
                        JsonNode request = JSON.readTree(line);
                        JsonNode response = handleMessage(request);
                        if (response != null) {
                            String responseStr = JSON.writeValueAsString(response);
                            log.trace("[{}] Stdio OUT: {}", getServerName(), responseStr);
                            stdioOut.println(responseStr);
                            stdioOut.flush();
                        }
                    } catch (Exception e) {
                        log.error("[{}] Error processing message: {}", getServerName(), e.getMessage(), e);
                    }
                } else {
                    // No input available — check if heartbeat needed
                    long now = System.currentTimeMillis();
                    if (now - lastHeartbeat >= 10_000) {
                        log.trace("[{}] Waiting for input... ({}s idle)",
                            getServerName(), (now - lastHeartbeat) / 1000);
                        lastHeartbeat = now;  // Reset to log again in 10s
                    }
                    Thread.sleep(10);  // Avoid busy-wait
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.info("[{}] Stdio interrupted", getServerName());
                break;
            } catch (IOException e) {
                log.error("[{}] Stdin read error: {}", getServerName(), e.getMessage(), e);
                break;
            }
        }

        log.info("[{}] Stdio message loop ended", getServerName());

        if (onEofCallback != null) {
            try {
                onEofCallback.run();
            } catch (Exception e) {
                log.error("[{}] EOF callback error: {}", getServerName(), e.getMessage(), e);
            }
        }
    }

    /**
     * Handle a JSON-RPC message and return the response.
     * Public to allow use with DevMcpUtils.runStdioLoopWithHandler().
     *
     * @param request Parsed JSON-RPC request
     * @return Response JsonNode, or null for notifications
     */
    public JsonNode handleMessage(JsonNode request) {
        String method = request.path("method").asText("");
        JsonNode id = request.get("id");

        // Notifications (no id) - no response
        if (id == null) {
            if ("notifications/initialized".equals(method) || "initialized".equals(method)) {
                log.debug("Client initialized (notification)");
            }
            return null;
        }

        McpContext ctx = getContext("");
        McpEndpointHandler handler = getEndpointHandler();

        try {
            Map<String, Object> result = switch (method) {
                case "initialize" -> handler.processInitialize(request.get("params"));
                case "ping" -> Map.of();
                case "tools/list" -> handler.processToolsList(ctx);
                case "tools/call" -> {
                    JsonNode params = request.get("params");
                    String name = params.path("name").asText();
                    JsonNode args = params.has("arguments")
                        ? params.get("arguments")
                        : JSON.createObjectNode();
                    long startTime = System.currentTimeMillis();
                    Map<String, Object> toolResult = handler.processToolCall(ctx, name, args);
                    if (toolCallListener != null) {
                        long duration = System.currentTimeMillis() - startTime;
                        boolean isError = toolResult.containsKey("isError")
                                && Boolean.TRUE.equals(toolResult.get("isError"));
                        toolCallListener.onToolCall(name, duration, !isError);
                    }
                    yield toolResult;
                }
                default -> null;
            };

            if (result == null) {
                return errorResponse(id, -32601, "Method not found: " + method);
            }
            return successResponse(id, result);
        } catch (Exception e) {
            log.error("Error handling {}: {}", method, e.getMessage(), e);
            return errorResponse(id, -32603, "Internal error: " + e.getMessage());
        }
    }

    private JsonNode successResponse(JsonNode id, Object result) {
        ObjectNode response = JSON.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id);
        response.set("result", JSON.valueToTree(result));
        return response;
    }

    private JsonNode errorResponse(JsonNode id, int code, String message) {
        ObjectNode response = JSON.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id);
        ObjectNode error = JSON.createObjectNode();
        error.put("code", code);
        error.put("message", message);
        response.set("error", error);
        return response;
    }
}
