package com.sodol.dscw.mcp.tools.conversation_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistryRealPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

/**
 * Start a three-way conversation session.
 */
public class ConversationStartTool extends McpTool implements ConversationTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "conversation_start"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Project root path (required for remote connections)");

        ObjectNode nameProp = props.putObject("name");
        nameProp.put("type", "string");
        nameProp.put("description", "Human-readable session name (optional)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        return new ToolSchema("conversation_start",
            "Start a three-way conversation session. Call this when the human uses the \"3waym\" " +
            "keyword to initiate collaborative work. Returns a session ID that the other AI needs to join.\n\n" +
            "After starting, you should:\n" +
            "1. Log the human's message with conversation_send\n" +
            "2. Share the session ID so the other AI can join\n" +
            "3. Use conversation_read before each response to check for messages",
            inputSchema);
    }

    private final SandboxRegistryRealPaths registry;

    public ConversationStartTool(SandboxRegistryRealPaths registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty
    @JsonPropertyDescription("Human-readable session name (optional)")
    private String name;

    @Override
    public ToolResult run() {
        try {
            ConversationManager manager = ConversationManager.getInstance(registry.getCurrentDirectory());
            ObjectNode result = manager.startSession(name);
            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));
        } catch (Exception e) {
            log.error("conversation_start error: {}", e.getMessage(), e);
            return ToolResult.error("Failed to start session: " + e.getMessage());
        }
    }
}
