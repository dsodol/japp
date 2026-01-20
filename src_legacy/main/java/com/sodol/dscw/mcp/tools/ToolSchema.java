package com.sodol.dscw.mcp.tools;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Schema definition for an MCP tool.
 * Provided by the registrar when adding a tool to the server.
 *
 * @param name Tool name as exposed in tools/list
 * @param description Human-readable description (may include dynamic info like available roots)
 * @param inputSchema JSON Schema for tool arguments
 */
public record ToolSchema(String name, String description, JsonNode inputSchema) {}
