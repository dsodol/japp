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
import com.sun.jdi.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.function.Consumer;

/**
 * Evaluate a simple expression.
 */
public class DebugEvalTool extends McpTool implements DebugTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "debug_eval"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode exprProp = props.putObject("expr");
        exprProp.put("type", "string");
        exprProp.put("description", "Expression to evaluate");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        ArrayNode required = JSON.createArrayNode();
        required.add("expr");
        inputSchema.set("required", required);

        return new ToolSchema("debug_eval",
            "Evaluates a simple expression: field access (obj.field) or method call (obj.method()).",
            inputSchema, new ToolSchema.Hints(false, true, false, false));
    }

    public DebugEvalTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Expression to evaluate")
    private String expr;

    @Override
    public ToolResult run() {
        log.trace("debugEval: expr={}", expr);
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
            Value result = session.evaluateExpression(frame, expr);

            notifyExecuted();
            return ToolResult.success(expr + " = " + session.formatValue(result));

        } catch (Exception e) {
            log.error("debugEval error: {}", e.getMessage(), e);
            return ToolResult.error("Error evaluating '" + expr + "': " + e.getMessage());
        }
    }
}
