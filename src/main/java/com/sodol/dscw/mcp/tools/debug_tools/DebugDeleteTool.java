package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sun.jdi.request.BreakpointRequest;
import com.sun.jdi.request.ClassPrepareRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

/**
 * Delete breakpoint(s).
 */
public class DebugDeleteTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_delete"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode idProp = props.putObject("id");
        idProp.put("type", "string");
        idProp.put("description", "Breakpoint ID or 'all'");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        ArrayNode required = JSON.createArrayNode();
        required.add("id");
        inputSchema.set("required", required);

        return new ToolSchema("debug_delete",
            "Deletes a breakpoint by ID, or 'all' to clear all breakpoints.",
            inputSchema, new ToolSchema.Hints(false, false, true, false));
    }

    public DebugDeleteTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Breakpoint ID or 'all'")
    private String id;

    @Override
    public ToolResult run() {
        log.trace("debugDelete: id={}", id);
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.error("Not connected. Call debug_connect first.");
        }

        var breakpoints = session.getBreakpoints();
        var deferred = session.getDeferredBreakpoints();
        var classPrepareRequests = session.getClassPrepareRequests();

        if ("all".equalsIgnoreCase(id)) {
            int activeCount = breakpoints.size();
            int deferredCount = deferred.size();

            for (BreakpointRequest bp : breakpoints.values()) {
                bp.disable();
                session.getVm().eventRequestManager().deleteEventRequest(bp);
            }
            breakpoints.clear();

            for (ClassPrepareRequest cpr : classPrepareRequests.keySet()) {
                cpr.disable();
                session.getVm().eventRequestManager().deleteEventRequest(cpr);
            }
            classPrepareRequests.clear();
            deferred.clear();

            notifyExecuted();
            return ToolResult.success("Deleted " + activeCount + " active and " + deferredCount + " deferred breakpoints.");
        }

        BreakpointRequest bp = breakpoints.remove(id);
        if (bp != null) {
            bp.disable();
            session.getVm().eventRequestManager().deleteEventRequest(bp);
            notifyExecuted();
            return ToolResult.success("Deleted breakpoint " + id);
        }

        var deferredBp = deferred.remove(id);
        if (deferredBp != null) {
            classPrepareRequests.entrySet().removeIf(entry -> {
                if (entry.getValue().equals(id)) {
                    entry.getKey().disable();
                    session.getVm().eventRequestManager().deleteEventRequest(entry.getKey());
                    return true;
                }
                return false;
            });
            notifyExecuted();
            return ToolResult.success("Deleted deferred breakpoint " + id);
        }

        return ToolResult.error("Breakpoint not found: " + id);
    }
}
