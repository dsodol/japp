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
 * Resume execution.
 */
public class DebugResumeTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_resume"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_resume",
            "Resumes execution. Returns immediately (use debug_continue to wait for breakpoint).",
            inputSchema, new ToolSchema.Hints(false, false, true, false));
    }

    public DebugResumeTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        log.trace("debugResume: starting");
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.error("Not connected. Call debug_connect first.");
        }
        if (!session.isSuspended()) {
            return ToolResult.error("Not suspended.");
        }

        try {
            session.getVm().resume();
            session.setSuspended(false);
            session.setCurrentThread(null);
            session.setCurrentFrameIndex(0);
            session.setStopReason(null);
            session.getStoppedEvents().clear();

            notifyExecuted();
            return ToolResult.success("Resumed. Use debug_continue to wait for breakpoint, or debug_suspend to pause again.");

        } catch (Exception e) {
            log.error("debugResume error: {}", e.getMessage(), e);
            return ToolResult.error("Error resuming: " + e.getMessage());
        }
    }
}
