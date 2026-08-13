package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sun.jdi.request.BreakpointRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

/**
 * List all breakpoints.
 */
public class DebugBreaksTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_breaks"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_breaks",
            "Lists all active breakpoints.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    public DebugBreaksTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        log.trace("debugBreaks: starting");
        DebugSession session = DebugSession.getInstance();

        var breakpoints = session.getBreakpoints();
        var deferred = session.getDeferredBreakpoints();

        if (breakpoints.isEmpty() && deferred.isEmpty()) {
            return ToolResult.success("No breakpoints set.");
        }

        StringBuilder sb = new StringBuilder();

        if (!breakpoints.isEmpty()) {
            sb.append("=== Active Breakpoints (").append(breakpoints.size()).append(") ===\n");
            for (var entry : breakpoints.entrySet()) {
                BreakpointRequest bp = entry.getValue();
                sb.append("  ").append(entry.getKey()).append(": ")
                  .append(session.formatLocation(bp.location()))
                  .append(bp.isEnabled() ? "" : " [disabled]")
                  .append("\n");
            }
        }

        if (!deferred.isEmpty()) {
            sb.append("=== Deferred Breakpoints (").append(deferred.size()).append(") ===\n");
            for (var entry : deferred.entrySet()) {
                var d = entry.getValue();
                sb.append("  ").append(entry.getKey()).append(": ")
                  .append(d.location())
                  .append(" [waiting for class to load]\n");
            }
        }

        notifyExecuted();
        return ToolResult.success(sb.toString());
    }
}
