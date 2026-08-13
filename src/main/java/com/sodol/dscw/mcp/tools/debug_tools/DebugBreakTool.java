package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
 * Set a breakpoint.
 */
public class DebugBreakTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_break"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode locProp = props.putObject("location");
        locProp.put("type", "string");
        locProp.put("description", "Breakpoint location (e.g., 'DSBaseApp:527' or 'DSBaseApp.run')");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        ArrayNode required = JSON.createArrayNode();
        required.add("location");
        inputSchema.set("required", required);

        return new ToolSchema("debug_break",
            "Sets a breakpoint. Location format: 'ClassName:line' or 'ClassName.methodName'",
            inputSchema, new ToolSchema.Hints(false, false, false, false));
    }

    public DebugBreakTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Breakpoint location")
    private String location;

    @Override
    public ToolResult run() {
        log.trace("debugBreak: location={}", location);
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.error("Not connected. Call debug_connect first.");
        }

        try {
            Location jdiLocation = session.parseLocation(location);
            if (jdiLocation != null) {
                BreakpointRequest bp = session.getVm().eventRequestManager().createBreakpointRequest(jdiLocation);
                bp.enable();

                String id = session.nextBreakpointId();
                session.getBreakpoints().put(id, bp);

                notifyExecuted();
                return ToolResult.success("Breakpoint " + id + " set at " + session.formatLocation(jdiLocation));
            }

            // Class not loaded - defer the breakpoint
            String id = session.nextBreakpointId();
            session.addDeferredBreakpoint(id, location);
            notifyExecuted();
            return ToolResult.success("Deferring breakpoint " + id + ": " + location + ". Will be set when class loads.");

        } catch (Exception e) {
            log.error("debugBreak error: {}", e.getMessage(), e);
            return ToolResult.error("Error setting breakpoint: " + e.getMessage());
        }
    }
}
