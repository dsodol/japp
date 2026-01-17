package com.sodol.japp.ui;

import java.util.Map;

/**
 * Represents a complete HTTP exchange (request + response).
 * Used by HttpLogPanel for display.
 *
 * This is a shared data structure used by:
 * - MCPInspectorFrame (client-side HTTP logging)
 * - McpServerGenericMonitorFrame (server-side HTTP logging)
 */
public record HttpLogPanel_HttpExchange(
    long timestamp,
    String method,
    String url,
    Map<String, String> requestHeaders,
    String requestBody,
    int statusCode,
    String statusText,
    Map<String, String> responseHeaders,
    String responseBody,
    long durationMs
) {
    /**
     * Create an info message (displayed as orange bubble).
     */
    public static HttpLogPanel_HttpExchange info(String message) {
        return new HttpLogPanel_HttpExchange(
            System.currentTimeMillis(),
            "INFO",
            message,
            null, null,
            0, null,
            null, null,
            0
        );
    }

    /**
     * Create an error message (displayed as red bubble).
     */
    public static HttpLogPanel_HttpExchange error(String message) {
        return new HttpLogPanel_HttpExchange(
            System.currentTimeMillis(),
            "ERROR",
            message,
            null, null,
            0, null,
            null, null,
            0
        );
    }

    /**
     * Check if this is an info message (not a real HTTP exchange).
     */
    public boolean isInfo() {
        return "INFO".equals(method);
    }

    /**
     * Check if this is an error message (not a real HTTP exchange).
     */
    public boolean isError() {
        return "ERROR".equals(method);
    }
}
