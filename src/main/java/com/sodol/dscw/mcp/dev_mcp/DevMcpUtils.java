package com.sodol.dscw.mcp.dev_mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.infra.AppLogger;
import com.sodol.infra.SandboxRegistryRealPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

/**
 * Utility methods for DevMcp and TestMcp.
 * Extracted to allow TestMcp to reuse parsing/setup without loading DevMcp's tool imports.
 */
public class DevMcpUtils {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());


    /**
     * Create SandboxRegistryRealPaths from parsed configuration.
     * Exits on error if sandbox cannot be created.
     *
     * @param config Parsed configuration
     * @return Registry instance
     */
    public static SandboxRegistryRealPaths createRegistry(DevMcpUtils2.Config config) {
        try {
            var registry = new SandboxRegistryRealPaths(
                config.workingDirectory(),
                config.roots().toArray(new String[0])
            );
            log.info("Sandbox registry created, roots: {}", config.roots());
            return registry;
        } catch (IllegalArgumentException e) {
            log.error("Error creating sandbox: {}", e.getMessage());
            System.err.println("Error creating sandbox: " + e.getMessage());
            System.exit(1);
            return null;  // Unreachable
        }
    }


    /**
     * Log the current process and its parent chain with full command lines.
     * Helps identify which application launched this MCP server.
     */
    public static void logProcessTree() {
        java.util.List<ProcessHandle> chain = new java.util.ArrayList<>();
        ProcessHandle proc = ProcessHandle.current();
        long currentPid = proc.pid();
        chain.add(proc);
        while (proc.parent().isPresent()) {
            proc = proc.parent().get();
            chain.add(proc);
        }

        log.info("Process tree:");
        for (int i = chain.size() - 1; i >= 0; i--) {
            ProcessHandle p = chain.get(i);
            ProcessHandle.Info info = p.info();

            int depth = chain.size() - 1 - i;
            String indent = "  ".repeat(depth);

            String exe = info.command()
                .map(c -> {
                    int lastSlash = Math.max(c.lastIndexOf('/'), c.lastIndexOf('\\'));
                    return lastSlash >= 0 ? c.substring(lastSlash + 1) : c;
                })
                .orElse("?");

            String cmdLine;
            if (p.pid() == currentPid) {
                StringBuilder sb = new StringBuilder();
                sb.append(info.command().orElse("java"));
                java.lang.management.RuntimeMXBean runtime = java.lang.management.ManagementFactory.getRuntimeMXBean();
                for (String arg : runtime.getInputArguments()) {
                    sb.append(" ").append(arg);
                }
                String javaCmd = System.getProperty("sun.java.command", "");
                if (!javaCmd.isEmpty()) {
                    sb.append(" ").append(javaCmd);
                }
                cmdLine = sb.toString();
            } else {
                String winCmdLine = com.sodol.infra.windows.ProcessUtils.getCommandLine(p.pid());
                cmdLine = (winCmdLine != null) ? winCmdLine : exe;
            }

            log.info("{}[{}] {}", indent, p.pid(), cmdLine);
        }
    }


    // ═══════════════════════════════════════════════════════════════════════════
    // STDIO PROCEDURES (preserved for reference)
    // ═══════════════════════════════════════════════════════════════════════════

    private static final String SERVER_NAME = "minimal-stdio-mcp";
    private static final String SERVER_VERSION = "1.0.0";
    private static final String PROTOCOL_VERSION = "2024-11-05";


    /**
     * Capture stdout and redirect System.out to stderr.
     * Returns a UTF-8 PrintStream over raw stdout for JSON-RPC responses.
     * On Windows, System.out defaults to the OS console codepage, which mangles non-ASCII;
     * wrapping FileDescriptor.out with a UTF-8 PrintStream guarantees byte-level UTF-8.
     */
    public static PrintStream captureStdout() {
        PrintStream stdout = new PrintStream(
                new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
        System.setOut(System.err);
        return stdout;
    }

    /**
     * Start heartbeat thread that logs every 10 seconds when idle.
     */
    public static void startHeartbeat(AtomicLong lastInputTime) {
        Thread heartbeat = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(10_000);
                    long idle = System.currentTimeMillis() - lastInputTime.get();
                    log("HEARTBEAT", "Listening on stdin, idle for " + (idle / 1000) + " seconds");
                } catch (InterruptedException e) {
                    break;
                }
            }
        }, "heartbeat");
        heartbeat.setDaemon(true);
        heartbeat.start();
        log("DEBUG", "Heartbeat thread started (10s interval)");
    }

    /**
     * Run the stdio message loop. Blocks until stdin closes.
     */
    public static void runStdioLoop(PrintStream stdout, AtomicLong lastInputTime) {
        log("INFO", SERVER_NAME + " starting...");
        log("INFO", "PID: " + ProcessHandle.current().pid());

        ObjectMapper json = new ObjectMapper();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8))) {

            log("INFO", "Listening on stdin...");

            String line;
            while ((line = reader.readLine()) != null) {
                lastInputTime.set(System.currentTimeMillis());

                if (line.trim().isEmpty()) {
                    continue;
                }

                log("TRACE", "[STDIN] " + line);

                try {
                    String response = handleJsonRpc(json, line);
                    if (response != null) {
                        sendResponse(stdout, response);
                    }
                } catch (Exception e) {
                    log("ERROR", "Error processing message: " + e.getMessage());
                    sendResponse(stdout, errorResponse(json, null, -32700, "Parse error: " + e.getMessage()));
                }
            }

            log("INFO", "stdin closed, shutting down");

        } catch (Exception e) {
            log("ERROR", "Fatal error: " + e.getMessage());
            e.printStackTrace(System.err);
            System.exit(1);
        }
    }

    /**
     * Handle a JSON-RPC message. Returns response string or null for notifications.
     */
    public static String handleJsonRpc(ObjectMapper json, String line) throws Exception {
        JsonNode msg = json.readTree(line);

        String method = msg.path("method").asText(null);
        JsonNode id = msg.get("id");
        JsonNode params = msg.get("params");

        if (method == null) {
            log("WARN", "Received message without method, ignoring");
            return null;
        }

        log("DEBUG", "Processing method: " + method + (id != null ? " (id=" + id + ")" : " (notification)"));

        return switch (method) {
            case "initialize" -> handleInitialize(json, id, params);
            case "notifications/initialized" -> {
                log("INFO", "Client initialized, ready for operations");
                yield null;
            }
            case "tools/list" -> handleToolsList(json, id);
            case "tools/call" -> handleToolsCall(json, id, params);
            case "ping" -> successResponse(json, id, json.createObjectNode());
            default -> {
                log("WARN", "Unknown method: " + method);
                yield id != null ? errorResponse(json, id, -32601, "Method not found: " + method) : null;
            }
        };
    }

    private static String handleInitialize(ObjectMapper json, JsonNode id, JsonNode params) throws Exception {
        log("INFO", "Handling initialize request");

        if (params != null) {
            JsonNode clientInfo = params.get("clientInfo");
            if (clientInfo != null) {
                log("INFO", "Client: " + clientInfo.path("name").asText("unknown") +
                          " v" + clientInfo.path("version").asText("?"));
            }
        }

        ObjectNode result = json.createObjectNode();
        result.put("protocolVersion", PROTOCOL_VERSION);

        ObjectNode capabilities = json.createObjectNode();
        capabilities.set("tools", json.createObjectNode());
        result.set("capabilities", capabilities);

        ObjectNode serverInfo = json.createObjectNode();
        serverInfo.put("name", SERVER_NAME);
        serverInfo.put("version", SERVER_VERSION);
        result.set("serverInfo", serverInfo);

        return successResponse(json, id, result);
    }

    private static String handleToolsList(ObjectMapper json, JsonNode id) throws Exception {
        log("DEBUG", "Handling tools/list request");

        ObjectNode result = json.createObjectNode();
        ArrayNode tools = json.createArrayNode();

        // Echo tool
        ObjectNode echoTool = json.createObjectNode();
        echoTool.put("name", "echo");
        echoTool.put("description", "Echo back the input message. For testing.");
        ObjectNode echoSchema = json.createObjectNode();
        echoSchema.put("type", "object");
        ObjectNode echoProps = json.createObjectNode();
        ObjectNode messageProp = json.createObjectNode();
        messageProp.put("type", "string");
        messageProp.put("description", "The message to echo back");
        echoProps.set("message", messageProp);
        echoSchema.set("properties", echoProps);
        echoSchema.putArray("required").add("message");
        echoTool.set("inputSchema", echoSchema);
        tools.add(echoTool);

        // Server status tool
        ObjectNode statusTool = json.createObjectNode();
        statusTool.put("name", "server_status");
        statusTool.put("description", "Get server status information");
        ObjectNode statusSchema = json.createObjectNode();
        statusSchema.put("type", "object");
        statusSchema.put("additionalProperties", false);
        statusTool.set("inputSchema", statusSchema);
        tools.add(statusTool);

        result.set("tools", tools);
        return successResponse(json, id, result);
    }

    private static String handleToolsCall(ObjectMapper json, JsonNode id, JsonNode params) throws Exception {
        String toolName = params.path("name").asText(null);
        JsonNode arguments = params.get("arguments");

        log("DEBUG", "Handling tools/call: " + toolName);

        if (toolName == null) {
            return errorResponse(json, id, -32602, "Missing tool name");
        }

        ObjectNode result = json.createObjectNode();
        ArrayNode content = json.createArrayNode();

        switch (toolName) {
            case "echo" -> {
                String message = arguments != null ? arguments.path("message").asText("(no message)") : "(no message)";
                log("INFO", "Echo tool called with: " + message);
                ObjectNode textContent = json.createObjectNode();
                textContent.put("type", "text");
                textContent.put("text", "Echo: " + message);
                content.add(textContent);
            }
            case "server_status" -> {
                log("INFO", "Server status tool called");
                String status = String.format(
                    "Server: %s v%s\nProtocol: %s\nPID: %d",
                    SERVER_NAME, SERVER_VERSION, PROTOCOL_VERSION,
                    ProcessHandle.current().pid()
                );
                ObjectNode textContent = json.createObjectNode();
                textContent.put("type", "text");
                textContent.put("text", status);
                content.add(textContent);
            }
            default -> {
                return errorResponse(json, id, -32602, "Unknown tool: " + toolName);
            }
        }

        result.set("content", content);
        result.put("isError", false);
        return successResponse(json, id, result);
    }

    /**
     * Build a success response.
     */
    public static String successResponse(ObjectMapper json, JsonNode id, ObjectNode result) throws Exception {
        ObjectNode response = json.createObjectNode();
        response.put("jsonrpc", "2.0");
        response.set("id", id);
        response.set("result", result);
        return json.writeValueAsString(response);
    }

    /**
     * Build an error response.
     */
    public static String errorResponse(ObjectMapper json, JsonNode id, int code, String message) {
        try {
            ObjectNode response = json.createObjectNode();
            response.put("jsonrpc", "2.0");
            response.set("id", id);
            ObjectNode error = json.createObjectNode();
            error.put("code", code);
            error.put("message", message);
            response.set("error", error);
            return json.writeValueAsString(response);
        } catch (Exception e) {
            return "{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32603,\"message\":\"Internal error\"}}";
        }
    }

    /**
     * Send a response to stdout.
     */
    public static void sendResponse(PrintStream stdout, String response) {
        log("TRACE", "[STDOUT] " + response);
        stdout.println(response);
        stdout.flush();
    }

    /**
     * Log a message using SLF4J.
     */
    private static void log(String level, String message) {
        switch (level) {
            case "TRACE" -> log.trace(message);
            case "DEBUG" -> log.debug(message);
            case "INFO", "HEARTBEAT" -> log.info(message);
            case "WARN" -> log.warn(message);
            case "ERROR" -> log.error(message);
            default -> log.info("[{}] {}", level, message);
        }
    }
}
