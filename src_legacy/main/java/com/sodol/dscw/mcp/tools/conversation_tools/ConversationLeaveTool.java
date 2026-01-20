package com.sodol.dscw.mcp.tools.conversation_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
 * Leave the three-way conversation session.
 */
public class ConversationLeaveTool extends McpTool implements ConversationTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "conversation_leave"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Project root path (required for remote connections)");

        ObjectNode participantProp = props.putObject("participant");
        participantProp.put("type", "string");
        participantProp.put("description", "The participant leaving: claude_code or claude_ai");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        ArrayNode required = JSON.createArrayNode();
        required.add("participant");
        inputSchema.set("required", required);

        return new ToolSchema("conversation_leave",
            "Leave the three-way conversation session. Call this when the human indicates " +
            "the collaborative session is over (e.g., \"end 3waym\" or \"thanks, that's all\").",
            inputSchema);
    }

    private final SandboxRegistryRealPaths registry;

    public ConversationLeaveTool(SandboxRegistryRealPaths registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("The participant leaving: claude_code or claude_ai")
    private String participant;

    @Override
    public ToolResult run() {
        try {
            ConversationManager manager = ConversationManager.getInstance(registry.getCurrentDirectory());
            ObjectNode result = manager.leaveSession(participant);
            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));
        } catch (IllegalStateException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("conversation_leave error: {}", e.getMessage(), e);
            return ToolResult.error("Failed to leave session: " + e.getMessage());
        }
    }
}
