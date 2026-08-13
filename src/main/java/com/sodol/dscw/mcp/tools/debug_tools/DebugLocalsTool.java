package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sun.jdi.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.function.Consumer;

/**
 * Show local variables in the selected stack frame.
 */
public class DebugLocalsTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_locals"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_locals",
            "Shows local variables in the selected stack frame.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    public DebugLocalsTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        log.trace("debugLocals: starting");
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.error("Not connected. Call debug_connect first.");
        }
        if (!session.isSuspended() || session.getCurrentThread() == null) {
            return ToolResult.error("Not suspended. Use debug_suspend or hit a breakpoint first.");
        }

        try {
            List<StackFrame> frames = session.getCurrentThread().frames();
            int frameIndex = session.getCurrentFrameIndex();
            if (frameIndex >= frames.size()) {
                return ToolResult.error("Invalid frame index.");
            }

            StackFrame frame = frames.get(frameIndex);
            StringBuilder sb = new StringBuilder();
            sb.append("=== Locals at frame #").append(frameIndex).append(" ===\n");
            sb.append("Location: ").append(session.formatLocation(frame.location())).append("\n\n");

            // 'this' reference
            try {
                ObjectReference thisObj = frame.thisObject();
                if (thisObj != null) {
                    sb.append("  this = ").append(session.formatValue(thisObj)).append("\n");
                }
            } catch (Exception ignored) {
                // Static method, no 'this'
            }

            // Local variables
            try {
                List<LocalVariable> vars = frame.visibleVariables();
                if (vars.isEmpty()) {
                    sb.append("  (no local variables)\n");
                } else {
                    for (LocalVariable var : vars) {
                        Value val = frame.getValue(var);
                        sb.append("  ").append(var.name()).append(" = ").append(session.formatValue(val))
                          .append("  // ").append(var.typeName()).append("\n");
                    }
                }
            } catch (AbsentInformationException e) {
                sb.append("  (no debug info - compile with -g flag)\n");
            }

            notifyExecuted();
            return ToolResult.success(sb.toString());

        } catch (Exception e) {
            log.error("debugLocals error: {}", e.getMessage(), e);
            return ToolResult.error("Error getting locals: " + e.getMessage());
        }
    }
}
