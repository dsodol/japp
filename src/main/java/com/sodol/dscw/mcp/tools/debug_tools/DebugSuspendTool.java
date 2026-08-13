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
 * Suspend all threads.
 */
public class DebugSuspendTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_suspend"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_suspend",
            "Suspends all threads. Returns stack traces.",
            inputSchema, new ToolSchema.Hints(false, false, true, false));
    }

    public DebugSuspendTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        log.trace("debugSuspend: starting");
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.error("Not connected. Call debug_connect first.");
        }
        if (session.isSuspended()) {
            return ToolResult.error("Already suspended.");
        }

        try {
            session.getVm().suspend();
            session.setSuspended(true);
            session.setStopReason("manual suspend");

            session.setCurrentThread(session.findMainThread());
            session.setCurrentFrameIndex(0);

            StringBuilder sb = new StringBuilder();
            sb.append("SUSPENDED\n\n");

            for (ThreadReference thread : session.getVm().allThreads()) {
                session.appendThreadInfo(sb, thread);
            }

            notifyExecuted();
            return ToolResult.success(sb.toString());

        } catch (Exception e) {
            log.error("debugSuspend error: {}", e.getMessage(), e);
            return ToolResult.error("Error suspending: " + e.getMessage());
        }
    }
}
