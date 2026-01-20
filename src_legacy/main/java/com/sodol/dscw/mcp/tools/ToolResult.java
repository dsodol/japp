package com.sodol.dscw.mcp.tools;

/**
 * Result from MCP tool execution.
 * Used by both stdio and HTTP transports.
 */
public record ToolResult(boolean success, String text) {

    public static ToolResult success(String text) {
        return new ToolResult(true, text);
    }

    public static ToolResult error(String text) {
        return new ToolResult(false, text);
    }
}
