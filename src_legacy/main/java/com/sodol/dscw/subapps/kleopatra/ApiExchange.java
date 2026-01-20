package com.sodol.dscw.subapps.kleopatra;

/**
 * Represents a single API request/response exchange for logging.
 */
public record ApiExchange(
    long timestamp,
    String requestBody,
    String responseBody,
    int statusCode,
    String statusMessage,
    long durationMs,
    int inputTokens,
    int outputTokens,
    String errorMessage   // null if no error
) {
    /**
     * Create an exchange for a successful API call.
     */
    public static ApiExchange success(String requestBody, String responseBody,
            int statusCode, long durationMs, int inputTokens, int outputTokens) {
        return new ApiExchange(
            System.currentTimeMillis(),
            requestBody,
            responseBody,
            statusCode,
            "OK",
            durationMs,
            inputTokens,
            outputTokens,
            null
        );
    }

    /**
     * Create an exchange for a failed API call.
     */
    public static ApiExchange error(String requestBody, String responseBody,
            int statusCode, String statusMessage, long durationMs, String errorMessage) {
        return new ApiExchange(
            System.currentTimeMillis(),
            requestBody,
            responseBody,
            statusCode,
            statusMessage,
            durationMs,
            0,
            0,
            errorMessage
        );
    }

    /**
     * Create an info message (not an actual API call).
     */
    public static ApiExchange info(String message) {
        return new ApiExchange(
            System.currentTimeMillis(),
            null,
            null,
            0,
            "INFO",
            0,
            0,
            0,
            message
        );
    }

    public boolean isInfo() {
        return "INFO".equals(statusMessage) && statusCode == 0;
    }

    public boolean isError() {
        return errorMessage != null && !isInfo();
    }
}
