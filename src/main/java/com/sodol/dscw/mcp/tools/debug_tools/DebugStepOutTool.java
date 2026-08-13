package com.sodol.dscw.mcp.tools.debug_tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sun.jdi.request.StepRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

/**
 * Run until current method returns.
 */
public class DebugStepOutTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_step_out"; }

    public static ToolSchema schema() {
        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", JSON.createObjectNode());

        return new ToolSchema("debug_step_out",
            "Runs until current method returns. Must be suspended first. Returns elapsed time in nanoseconds.",
            inputSchema, new ToolSchema.Hints(false, false, false, false));
    }

    public DebugStepOutTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @Override
    public ToolResult run() {
        return DebugStepHelper.step(StepRequest.STEP_OUT, this::notifyExecuted);
    }
}
