package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sun.jdi.ThreadReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

/**
 * List all threads.
 */
public class DebugThreadsTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_threads"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_threads",
            "Lists all threads with their status. Use debug_suspend first for stack traces.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    public DebugThreadsTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        log.trace("debugThreads: starting");
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.error("Not connected. Call debug_connect first.");
        }

        try {
            StringBuilder sb = new StringBuilder();
            sb.append("=== Threads ===\n\n");

            for (ThreadReference thread : session.getVm().allThreads()) {
                session.appendThreadInfo(sb, thread);
            }

            notifyExecuted();
            return ToolResult.success(sb.toString());

        } catch (Exception e) {
            log.error("debugThreads error: {}", e.getMessage(), e);
            return ToolResult.error("Error listing threads: " + e.getMessage());
        }
    }
}
