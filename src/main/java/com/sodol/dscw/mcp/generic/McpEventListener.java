package com.sodol.dscw.mcp.generic;

/**
 * Listener for MCP events.
 */
public interface McpEventListener {
    void onToolCall(String toolName, String params, String result, long durationMs);
}
