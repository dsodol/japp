package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

/**
 * Disconnect debugger and clear breakpoints.
 */
public class DebugDisconnectTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_disconnect"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_disconnect",
            "Disconnects debugger, removes all breakpoints, resumes app if suspended.",
            inputSchema, new ToolSchema.Hints(false, false, true, false));
    }

    public DebugDisconnectTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        log.trace("debugDisconnect: starting");
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.success("Not connected.");
        }

        try {
            session.clearBreakpoints();

            if (session.isSuspended() && session.getVm() != null) {
                session.getVm().resume();
            }

            session.cleanup();
            notifyExecuted();
            return ToolResult.success("Disconnected. All breakpoints cleared.");

        } catch (Exception e) {
            log.error("debugDisconnect error: {}", e.getMessage(), e);
            session.cleanup();
            return ToolResult.error("Error during disconnect: " + e.getMessage());
        }
    }
}
