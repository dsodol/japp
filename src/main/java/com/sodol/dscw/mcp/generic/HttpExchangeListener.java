package com.sodol.dscw.mcp.generic;

import java.util.Map;

/**
 * Listener for HTTP exchanges (for monitoring UI).
 * Called after each complete HTTP request/response cycle.
 */
@FunctionalInterface
public interface HttpExchangeListener {
    void onExchange(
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
    );
}
