package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
 * Select a stack frame for variable inspection.
 */
public class DebugFrameTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_frame"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode indexProp = props.putObject("index");
        indexProp.put("type", "integer");
        indexProp.put("description", "Frame index (0 = top)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        ArrayNode required = JSON.createArrayNode();
        required.add("index");
        inputSchema.set("required", required);

        return new ToolSchema("debug_frame",
            "Selects a stack frame for variable inspection (0 = top of stack).",
            inputSchema, new ToolSchema.Hints(false, false, true, false));
    }

    public DebugFrameTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Frame index (0 = top)")
    private Integer index;

    @Override
    public ToolResult run() {
        log.trace("debugFrame: index={}", index);
        DebugSession session = DebugSession.getInstance();

        if (!session.isConnected()) {
            return ToolResult.error("Not connected. Call debug_connect first.");
        }
        if (!session.isSuspended() || session.getCurrentThread() == null) {
            return ToolResult.error("Not suspended. Use debug_suspend or hit a breakpoint first.");
        }

        try {
            List<StackFrame> frames = session.getCurrentThread().frames();
            if (index < 0 || index >= frames.size()) {
                return ToolResult.error("Invalid frame index. Valid range: 0-" + (frames.size() - 1));
            }

            session.setCurrentFrameIndex(index);
            StackFrame frame = frames.get(index);

            notifyExecuted();
            return ToolResult.success("Selected frame #" + index + ": " + session.formatLocation(frame.location()));

        } catch (Exception e) {
            log.error("debugFrame error: {}", e.getMessage(), e);
            return ToolResult.error("Error selecting frame: " + e.getMessage());
        }
    }
}
