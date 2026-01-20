package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Holds tool metadata: factory for creating instances, schema for tools/list.
 * Thread-safe for concurrent access after server start.
 */
public class ToolEntry {
    private final Supplier<McpTool> factory;
    private final ToolSchema schema;

    /**
     * Create a tool entry with factory and schema.
     * @param factory Supplier that creates tool instances (called per invocation)
     * @param schema Tool schema (name, description, inputSchema)
     */
    public ToolEntry(Supplier<McpTool> factory, ToolSchema schema) {
        this.factory = factory;
        this.schema = schema;
    }

    public String getName() {
        return schema.name();
    }

    public Map<String, Object> toMap() {
        return Map.of(
            "name", schema.name(),
            "description", schema.description(),
            "inputSchema", schema.inputSchema()
        );
    }

    /**
     * Create a new tool instance.
     */
    public McpTool instantiate() {
        return factory.get();
    }

    /**
     * Get the tool schema.
     */
    public ToolSchema schema() {
        return schema;
    }

    public ToolResult execute(JsonNode args) {
        McpTool instance = instantiate();
        try {
            McpServerStandalone.JSON.readerForUpdating(instance).readValue(args);
        } catch (Exception e) {
            return ToolResult.error("Failed to parse arguments: " + e.getMessage());
        }
        return instance.run();
    }
}
