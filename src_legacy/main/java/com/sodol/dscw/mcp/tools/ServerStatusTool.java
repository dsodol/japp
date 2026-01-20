package com.sodol.dscw.mcp.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.function.Consumer;

/**
 * Returns server status information.
 * Useful for testing MCP connectivity and checking server health.
 */
public class ServerStatusTool extends McpTool {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String serverName;
    private final String serverVersion;

    public ServerStatusTool(String serverName, String serverVersion, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.serverName = serverName;
        this.serverVersion = serverVersion;
    }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.put("additionalProperties", false);

        return new ToolSchema("server_status", "Get server status information", inputSchema);
    }

    @Override
    public String getToolName() {
        return "server_status";
    }

    @Override
    public ToolResult run() {
        String status = String.format(
            "Server: %s v%s\nPID: %d",
            serverName, serverVersion,
            ProcessHandle.current().pid()
        );
        return ToolResult.success(status);
    }
}
