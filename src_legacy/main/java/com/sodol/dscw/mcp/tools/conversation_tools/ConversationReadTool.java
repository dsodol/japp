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
 * Read messages from the three-way conversation.
 */
public class ConversationReadTool extends McpTool implements ConversationTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "conversation_read"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Project root path (required for remote connections)");

        ObjectNode afterIdProp = props.putObject("after_id");
        afterIdProp.put("type", "integer");
        afterIdProp.put("description", "Only return messages after this ID (for polling)");

        ObjectNode limitProp = props.putObject("limit");
        limitProp.put("type", "integer");
        limitProp.put("description", "Maximum messages to return (default: 50)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        return new ToolSchema("conversation_read",
            "Read messages from the three-way conversation. Call this:\n" +
            "1. After joining a session (to catch up)\n" +
            "2. Before responding to the human (to see if the other AI said something)\n" +
            "3. When waiting for the other AI to respond (poll in a loop)\n\n" +
            "When orchestrating a multi-step task, you can send a question to the other AI, " +
            "then poll conversation_read until they respond, then continue your work. " +
            "This allows real-time collaboration without requiring the human to relay messages.",
            inputSchema);
    }

    private final SandboxRegistryRealPaths registry;

    public ConversationReadTool(SandboxRegistryRealPaths registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty
    @JsonPropertyDescription("Only return messages after this ID (for polling)")
    private Integer after_id;

    @JsonProperty
    @JsonPropertyDescription("Maximum messages to return (default: 50)")
    private Integer limit;

    @Override
    public ToolResult run() {
        try {
            ConversationManager manager = ConversationManager.getInstance(registry.getCurrentDirectory());
            int afterId = after_id != null ? after_id : 0;
            int maxLimit = limit != null ? limit : 50;
            ObjectNode result = manager.readMessages(afterId, maxLimit);
            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));
        } catch (IllegalStateException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("conversation_read error: {}", e.getMessage(), e);
            return ToolResult.error("Failed to read messages: " + e.getMessage());
        }
    }
}
