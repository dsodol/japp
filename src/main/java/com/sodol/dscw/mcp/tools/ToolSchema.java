package com.sodol.dscw.mcp.tools;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/**
 * Schema definition for an MCP tool.
 * Provided by the registrar when adding a tool to the server.
 *
 * @param name Tool name as exposed in tools/list
 * @param description Human-readable description (may include dynamic info like available roots)
 * @param inputSchema JSON Schema for tool arguments
 * @param maxResultSizeChars Per-tool override of Claude Code's persist-to-disk threshold,
 *        emitted as the _meta "anthropic/maxResultSizeChars" annotation. 0 = unset (omit it).
 *        Claude Code clamps to a 500_000-char ceiling.
 */
public record ToolSchema(String name, String description, JsonNode inputSchema, int maxResultSizeChars) {

    /** Convenience constructor for tools with no result-size override (annotation omitted). */
    public ToolSchema(String name, String description, JsonNode inputSchema) {
        this(name, description, inputSchema, 0);
    }

    /**
     * Build the tools/list entry for this tool. Emits the per-tool _meta annotation
     * "anthropic/maxResultSizeChars" only when a positive cap is set, so Claude Code lets
     * larger results from this tool pass through inline instead of persisting them to disk.
     */
    public Map<String, Object> toMap() {
        if (maxResultSizeChars <= 0) {
            return Map.of("name", name, "description", description, "inputSchema", inputSchema);
        }
        return Map.of(
            "name", name,
            "description", description,
            "inputSchema", inputSchema,
            "_meta", Map.of("anthropic/maxResultSizeChars", maxResultSizeChars));
    }
}
