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
 * Join an existing three-way conversation session.
 */
public class ConversationJoinTool extends McpTool implements ConversationTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "conversation_join"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Project root path (required for remote connections)");

        ObjectNode sessionIdProp = props.putObject("session_id");
        sessionIdProp.put("type", "string");
        sessionIdProp.put("description", "The session ID to join");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        ArrayNode required = JSON.createArrayNode();
        required.add("session_id");
        inputSchema.set("required", required);

        return new ToolSchema("conversation_join",
            "Join an existing three-way conversation session. Call this when the human says " +
            "\"3waym join <session_id>\". After joining, call conversation_read to see what " +
            "has been discussed, then participate by sending messages.\n\n" +
            "You are now part of a collaborative session with the human and another AI. " +
            "Check for new messages before each response using conversation_read.",
            inputSchema);
    }

    private final SandboxRegistryRealPaths registry;

    public ConversationJoinTool(SandboxRegistryRealPaths registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("The session ID to join")
    private String session_id;

    @Override
    public ToolResult run() {
        try {
            ConversationManager manager = ConversationManager.getInstance(registry.getCurrentDirectory());
            String participant = "claude_ai"; // HTTP clients are typically Claude.ai
            ObjectNode result = manager.joinSession(session_id, participant);
            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("conversation_join error: {}", e.getMessage(), e);
            return ToolResult.error("Failed to join session: " + e.getMessage());
        }
    }
}
