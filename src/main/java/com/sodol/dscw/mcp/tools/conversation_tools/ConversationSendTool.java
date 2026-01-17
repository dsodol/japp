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
 * Send a message to the three-way conversation.
 */
public class ConversationSendTool extends McpTool implements ConversationTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "conversation_send"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Project root path (required for remote connections)");

        ObjectNode textProp = props.putObject("text");
        textProp.put("type", "string");
        textProp.put("description", "The message content");

        ObjectNode fromProp = props.putObject("from");
        fromProp.put("type", "string");
        fromProp.put("description", "Sender: human_via_claude_code, human_via_claude_ai, claude_code, or claude_ai");

        ObjectNode toProp = props.putObject("to");
        toProp.put("type", "string");
        toProp.put("description", "Direct a message to a specific participant (optional)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        ArrayNode required = JSON.createArrayNode();
        required.add("text");
        required.add("from");
        inputSchema.set("required", required);

        return new ToolSchema("conversation_send",
            "Send a message to the three-way conversation. Use this to:\n" +
            "1. Log what the human said to you (from: \"human_via_claude_code\" or \"human_via_claude_ai\")\n" +
            "2. Send your own messages (from: \"claude_code\" or \"claude_ai\")\n" +
            "3. Ask the other AI a question and wait for response\n\n" +
            "When the human speaks to you during a 3waym session, ALWAYS log their message first, " +
            "then check for new messages, then respond.\n\n" +
            "You can address the other AI directly. They will see your message when they poll.",
            inputSchema);
    }

    private final SandboxRegistryRealPaths registry;

    public ConversationSendTool(SandboxRegistryRealPaths registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("The message content")
    private String text;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Sender identifier")
    private String from;

    @JsonProperty
    @JsonPropertyDescription("Direct recipient (optional)")
    private String to;

    @Override
    public ToolResult run() {
        try {
            ConversationManager manager = ConversationManager.getInstance(registry.getCurrentDirectory());
            ObjectNode result = manager.sendMessage(text, from, to);
            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));
        } catch (IllegalStateException e) {
            return ToolResult.error(e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ToolResult.error("Message sending interrupted");
        } catch (Exception e) {
            log.error("conversation_send error: {}", e.getMessage(), e);
            return ToolResult.error("Failed to send message: " + e.getMessage());
        }
    }
}
