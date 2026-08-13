package com.sodol.dscw.mcp.tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.function.Consumer;

/**
 * Simple echo tool for testing MCP connectivity.
 * Returns the provided message unchanged.
 */
public class EchoTool extends McpTool {

    private static final ObjectMapper JSON = new ObjectMapper();

    @JsonProperty(required = true)
    @JsonPropertyDescription("The message to echo back")
    private String message;

    public EchoTool() {
        this(null);
    }

    public EchoTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode messageProp = props.putObject("message");
        messageProp.put("type", "string");
        messageProp.put("description", "The message to echo back");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("message");

        return new ToolSchema("echo", "Echo back the input message. For testing.", inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    @Override
    public String getToolName() {
        return "echo";
    }

    @Override
    public ToolResult run() {
        return ToolResult.success("Echo: " + message);
    }
}
