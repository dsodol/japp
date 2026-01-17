package com.sodol.dscw.mcp.tools.conversation_tools;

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
 * Get the current status of the three-way conversation session.
 */
public class ConversationStatusTool extends McpTool implements ConversationTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "conversation_status"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Project root path (required for remote connections)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        return new ToolSchema("conversation_status",
            "Get the current status of the three-way conversation session. " +
            "Shows who has joined, message count, and session info.",
            inputSchema);
    }

    private final SandboxRegistryRealPaths registry;

    public ConversationStatusTool(SandboxRegistryRealPaths registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @Override
    public ToolResult run() {
        try {
            ConversationManager manager = ConversationManager.getInstance(registry.getCurrentDirectory());
            ObjectNode result = manager.getStatus();
            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));
        } catch (Exception e) {
            log.error("conversation_status error: {}", e.getMessage(), e);
            return ToolResult.error("Failed to get status: " + e.getMessage());
        }
    }
}
