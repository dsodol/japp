package com.sodol.dscw.subapps.kleopatra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HTTP client for Claude Messages API.
 *
 * API endpoint: https://api.anthropic.com/v1/messages
 * API key loaded from ~/.claude_api_key
 */
public class ClaudeApiClient {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String API_URL = "https://api.anthropic.com/v1/messages";
    private static final String ANTHROPIC_VERSION = "2023-06-01";
    private static final String DEFAULT_MODEL = "claude-3-haiku-20240307";
    private static final int DEFAULT_MAX_TOKENS = 4096;

    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    private final HttpClient httpClient;
    private String apiKey;
    private String model = DEFAULT_MODEL;

    public ClaudeApiClient() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    /**
     * Load API key from ~/.claude_api_key file.
     * @return true if key was loaded successfully
     */
    public boolean loadApiKey() {
        Path keyPath = Path.of(System.getProperty("user.home"), ".claude_api_key");
        try {
            if (!Files.exists(keyPath)) {
                log.error("API key file not found: {}", keyPath);
                return false;
            }
            apiKey = Files.readString(keyPath).trim();
            if (apiKey.isEmpty()) {
                log.error("API key file is empty: {}", keyPath);
                return false;
            }
            log.info("Loaded API key from {}", keyPath);
            return true;
        } catch (IOException e) {
            log.error("Failed to read API key: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Check if API key is available.
     */
    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isEmpty();
    }

    /**
     * Get the current model.
     */
    public String getModel() {
        return model;
    }

    /**
     * Set the model to use.
     */
    public void setModel(String model) {
        this.model = model;
    }

    /**
     * Response from the API.
     */
    public record ApiResponse(
        String content,
        int inputTokens,
        int outputTokens,
        String rawRequest,
        String rawResponse,
        int statusCode,
        long durationMs,
        String error
    ) {
        public boolean isSuccess() {
            return error == null && statusCode >= 200 && statusCode < 300;
        }
    }

    /**
     * Send a message to the Claude API.
     *
     * @param messages Conversation history
     * @param systemPrompt Optional system prompt (can be null)
     * @return API response with content and usage stats
     */
    public ApiResponse sendMessage(List<ChatMessage> messages, String systemPrompt) {
        if (!hasApiKey()) {
            return new ApiResponse(null, 0, 0, null, null, 0, 0, "No API key loaded");
        }

        long startTime = System.currentTimeMillis();

        try {
            // Build request body
            Map<String, Object> requestBody = new LinkedHashMap<>();
            requestBody.put("model", model);
            requestBody.put("max_tokens", DEFAULT_MAX_TOKENS);

            if (systemPrompt != null && !systemPrompt.isEmpty()) {
                requestBody.put("system", systemPrompt);
            }

            // Convert messages
            List<Map<String, String>> messageList = new ArrayList<>();
            for (ChatMessage msg : messages) {
                Map<String, String> m = new LinkedHashMap<>();
                m.put("role", msg.role());
                m.put("content", msg.content());
                messageList.add(m);
            }
            requestBody.put("messages", messageList);

            String requestJson = JSON.writeValueAsString(requestBody);
            log.debug("Request: {}", requestJson);

            // Build HTTP request
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(API_URL))
                    .header("Content-Type", "application/json")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .POST(HttpRequest.BodyPublishers.ofString(requestJson))
                    .timeout(Duration.ofSeconds(120))
                    .build();

            // Send request
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            long durationMs = System.currentTimeMillis() - startTime;
            String responseBody = response.body();
            int statusCode = response.statusCode();

            log.debug("Response ({}): {}", statusCode, responseBody);

            // Parse response
            if (statusCode >= 200 && statusCode < 300) {
                JsonNode root = JSON.readTree(responseBody);

                // Extract content
                String content = "";
                JsonNode contentArray = root.get("content");
                if (contentArray != null && contentArray.isArray()) {
                    for (JsonNode block : contentArray) {
                        if ("text".equals(block.path("type").asText())) {
                            content = block.path("text").asText();
                            break;
                        }
                    }
                }

                // Extract usage
                int inputTokens = root.path("usage").path("input_tokens").asInt(0);
                int outputTokens = root.path("usage").path("output_tokens").asInt(0);

                return new ApiResponse(
                    content,
                    inputTokens,
                    outputTokens,
                    requestJson,
                    responseBody,
                    statusCode,
                    durationMs,
                    null
                );
            } else {
                // Error response
                String errorMessage = "HTTP " + statusCode;
                try {
                    JsonNode errorRoot = JSON.readTree(responseBody);
                    if (errorRoot.has("error")) {
                        errorMessage = errorRoot.path("error").path("message").asText(errorMessage);
                    }
                } catch (Exception ignored) {}

                return new ApiResponse(
                    null,
                    0,
                    0,
                    requestJson,
                    responseBody,
                    statusCode,
                    durationMs,
                    errorMessage
                );
            }

        } catch (Exception e) {
            long durationMs = System.currentTimeMillis() - startTime;
            log.error("API request failed: {}", e.getMessage());
            return new ApiResponse(
                null,
                0,
                0,
                null,
                null,
                0,
                durationMs,
                e.getMessage()
            );
        }
    }
}
