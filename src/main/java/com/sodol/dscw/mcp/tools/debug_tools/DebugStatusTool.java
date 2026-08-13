package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sun.jdi.Location;
import com.sun.jdi.request.BreakpointRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

/**
 * Show debugger status.
 */
public class DebugStatusTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_status"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_status",
            "Shows connection state, current stop location, and active breakpoints.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    public DebugStatusTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        log.trace("debugStatus: starting");
        DebugSession session = DebugSession.getInstance();

        StringBuilder sb = new StringBuilder();

        sb.append("=== Debugger Status ===\n");
        sb.append("Connected: ").append(session.isConnected());
        if (session.isConnected()) {
            sb.append(" (port ").append(session.getConnectedPort()).append(")");
        }
        sb.append("\n");

        sb.append("Suspended: ").append(session.isSuspended()).append("\n");

        if (session.getStopReason() != null) {
            sb.append("Stop reason: ").append(session.getStopReason()).append("\n");
        }

        if (session.getCurrentThread() != null) {
            sb.append("Current thread: ").append(session.getCurrentThread().name()).append("\n");
            sb.append("Current frame: #").append(session.getCurrentFrameIndex()).append("\n");
        }

        var breakpoints = session.getBreakpoints();
        sb.append("\n=== Breakpoints (").append(breakpoints.size()).append(") ===\n");
        if (breakpoints.isEmpty()) {
            sb.append("  (none)\n");
        } else {
            for (var entry : breakpoints.entrySet()) {
                BreakpointRequest bp = entry.getValue();
                Location loc = bp.location();
                sb.append("  ").append(entry.getKey()).append(": ")
                  .append(session.formatLocation(loc))
                  .append(bp.isEnabled() ? "" : " [disabled]")
                  .append("\n");
            }
        }

        var deferred = session.getDeferredBreakpoints();
        if (!deferred.isEmpty()) {
            sb.append("\n=== Deferred Breakpoints (").append(deferred.size()).append(") ===\n");
            for (var entry : deferred.entrySet()) {
                var d = entry.getValue();
                sb.append("  ").append(entry.getKey()).append(": ")
                  .append(d.location())
                  .append(" [waiting for class]\n");
            }
        }

        notifyExecuted();
        return ToolResult.success(sb.toString());
    }
}
