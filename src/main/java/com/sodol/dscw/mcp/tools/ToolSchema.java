package com.sodol.dscw.mcp.tools;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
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
 * @param hints MCP tool annotations (readOnlyHint etc.). Null = annotations object omitted.
 */
public record ToolSchema(String name, String description, JsonNode inputSchema, int maxResultSizeChars, Hints hints) {

    /**
     * MCP tool annotations, emitted as the "annotations" object in the tools/list entry.
     * A null field omits that hint, leaving the client to assume the spec defaults
     * (readOnly=false, destructive=true, idempotent=false, openWorld=true) - so even
     * mutating tools benefit from explicit hints. Clients treat these as advisory;
     * Claude Code auto-approves readOnly tools instead of permission-prompting.
     */
    public record Hints(Boolean readOnly, Boolean destructive, Boolean idempotent, Boolean openWorld) {

        /** Local read: modifies nothing, repeatable, no network. */
        public static final Hints READ_ONLY = new Hints(true, false, true, false);

        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            if (readOnly != null) map.put("readOnlyHint", readOnly);
            if (destructive != null) map.put("destructiveHint", destructive);
            if (idempotent != null) map.put("idempotentHint", idempotent);
            if (openWorld != null) map.put("openWorldHint", openWorld);
            return map;
        }
    }

    /** Convenience constructor: no result-size override, no hints. */
    public ToolSchema(String name, String description, JsonNode inputSchema) {
        this(name, description, inputSchema, 0, null);
    }

    /** Convenience constructor: result-size override, no hints. */
    public ToolSchema(String name, String description, JsonNode inputSchema, int maxResultSizeChars) {
        this(name, description, inputSchema, maxResultSizeChars, null);
    }

    /** Convenience constructor: hints, no result-size override. */
    public ToolSchema(String name, String description, JsonNode inputSchema, Hints hints) {
        this(name, description, inputSchema, 0, hints);
    }

    /**
     * Build the tools/list entry for this tool. Emits the "annotations" object when hints
     * are set, and the per-tool _meta annotation "anthropic/maxResultSizeChars" only when a
     * positive cap is set, so Claude Code lets larger results from this tool pass through
     * inline instead of persisting them to disk.
     */
    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("description", description);
        map.put("inputSchema", inputSchema);
        if (hints != null) {
            map.put("annotations", hints.toMap());
        }
        if (maxResultSizeChars > 0) {
            map.put("_meta", Map.of("anthropic/maxResultSizeChars", maxResultSizeChars));
        }
        return map;
    }
}
