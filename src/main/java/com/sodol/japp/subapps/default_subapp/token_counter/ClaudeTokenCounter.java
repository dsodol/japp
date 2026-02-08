package com.sodol.japp.subapps.default_subapp.token_counter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 * HTTP client for Claude API token counting endpoint.
 */
public class ClaudeTokenCounter {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String API_URL = "https://api.anthropic.com/v1/messages/count_tokens";
    private static final String ANTHROPIC_VERSION = "2023-06-01";
    private static final String MODEL = "claude-sonnet-4-20250514";

    private static final ObjectMapper JSON = new ObjectMapper();

    protected final HttpClient httpClient;
    protected String apiKey;

    public ClaudeTokenCounter() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    /**
     * Load API key from perMachineStoragePath/.claude_api_key
     */
    public boolean loadApiKey(Path perMachineStoragePath) {
        Path keyPath = perMachineStoragePath.resolve(".claude_api_key");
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

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isEmpty();
    }

    /**
     * Result of token counting operation.
     */
    public record CountResult(int tokenCount, String error) {
        public boolean isSuccess() {
            return error == null;
        }
    }

    /**
     * Count tokens for the given text content.
     */
    public CountResult countTokens(String content) {
        if (!hasApiKey()) {
            return new CountResult(-1, "No API key");
        }

        try {
            Map<String, Object> requestBody = new LinkedHashMap<>();
            requestBody.put("model", MODEL);

            List<Map<String, String>> messages = new ArrayList<>();
            Map<String, String> msg = new LinkedHashMap<>();
            msg.put("role", "user");
            msg.put("content", content);
            messages.add(msg);
            requestBody.put("messages", messages);

            String requestJson = JSON.writeValueAsString(requestBody);
            log.trace("Request: {}", requestJson.length() > 200 ? requestJson.substring(0, 200) + "..." : requestJson);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(API_URL))
                    .header("Content-Type", "application/json")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .POST(HttpRequest.BodyPublishers.ofString(requestJson))
                    .timeout(Duration.ofSeconds(60))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            log.trace("Response status: {}, body: {}", response.statusCode(), response.body());

            if (response.statusCode() == 200) {
                JsonNode root = JSON.readTree(response.body());
                int tokens = root.path("input_tokens").asInt(0);
                return new CountResult(tokens, null);
            } else {
                String errorMsg = "HTTP " + response.statusCode();
                try {
                    JsonNode errorRoot = JSON.readTree(response.body());
                    String apiError = errorRoot.path("error").path("message").asText(null);
                    if (apiError != null) {
                        errorMsg = apiError;
                    }
                } catch (Exception ignored) {
                }
                log.warn("API error: {} - {}", response.statusCode(), response.body());
                return new CountResult(-1, errorMsg);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new CountResult(-1, "Interrupted");
        } catch (Exception e) {
            log.error("Token count failed: {}", e.getMessage(), e);
            return new CountResult(-1, e.getMessage());
        }
    }
}
