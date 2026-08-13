package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sun.jdi.StackFrame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.function.Consumer;

/**
 * Show stack trace of current thread.
 */
public class DebugStackTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_stack"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_stack",
            "Shows stack trace of current thread.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    public DebugStackTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        log.trace("debugStack: starting");
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.error("Not connected. Call debug_connect first.");
        }
        if (!session.isSuspended() || session.getCurrentThread() == null) {
            return ToolResult.error("Not suspended. Use debug_suspend or hit a breakpoint first.");
        }

        try {
            StringBuilder sb = new StringBuilder();
            sb.append("=== Stack trace: ").append(session.getCurrentThread().name()).append(" ===\n");

            List<StackFrame> frames = session.getCurrentThread().frames();
            for (int i = 0; i < frames.size(); i++) {
                StackFrame frame = frames.get(i);
                String marker = (i == session.getCurrentFrameIndex()) ? " -> " : "    ";
                sb.append(marker).append("#").append(i).append("  ")
                  .append(session.formatLocation(frame.location())).append("\n");
            }

            notifyExecuted();
            return ToolResult.success(sb.toString());

        } catch (Exception e) {
            log.error("debugStack error: {}", e.getMessage(), e);
            return ToolResult.error("Error getting stack: " + e.getMessage());
        }
    }
}
