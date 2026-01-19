package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * An MCP tool that forwards execution to a backend server.
 * Used by proxy mode to delegate tool calls to registered backends.
 *
 * <p>The tool captures all JSON arguments via {@code @JsonAnySetter} and
 * forwards them as a {@code tools/call} JSON-RPC request to the backend.</p>
 *
 * <p>On connection failure, returns a friendly error message instead of
 * propagating the exception.</p>
 */
public class ForwardingTool extends McpTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private final String backendAddress;  // e.g., "localhost:43877"
    private final String contextPath;     // e.g., "/mcp" or "/redaktor/mcp"
    private final String toolName;
    private final HttpClient httpClient;

    @Override
    public String getToolName() {
        return toolName;
    }

    /**
     * Captures all arguments from the JSON-RPC request.
     * Jackson deserializes arbitrary fields into this map.
     */
    private final Map<String, Object> arguments = new HashMap<>();

    /**
     * Create a forwarding tool.
     *
     * @param backendAddress Backend host:port (e.g., "localhost:43877")
     * @param contextPath    MCP context path on backend (e.g., "/mcp")
     * @param toolName       Name of the tool to call on the backend
     * @param httpClient     Shared HTTP client
     */
    public ForwardingTool(String backendAddress, String contextPath, String toolName, HttpClient httpClient) {
        super(null);  // No listener needed for forwarding
        this.backendAddress = backendAddress;
        this.contextPath = contextPath;
        this.toolName = toolName;
        this.httpClient = httpClient;
    }

    /**
     * Convenience constructor using default context path "/mcp".
     */
    public ForwardingTool(String backendAddress, String toolName, HttpClient httpClient) {
        this(backendAddress, "/mcp", toolName, httpClient);
    }

    @JsonAnySetter
    public void setArgument(String key, Object value) {
        arguments.put(key, value);
    }

    @Override
    public ToolResult run() {
        // Build JSON-RPC request
        Map<String, Object> request = Map.of(
            "jsonrpc", "2.0",
            "id", 1,
            "method", "tools/call",
            "params", Map.of("name", toolName, "arguments", arguments)
        );

        String uri = "http://" + backendAddress + contextPath;

        try {
            String requestBody = JSON.writeValueAsString(request);
            log.trace("Forwarding tool '{}' to {}", toolName, uri);
            log.trace("Request: {}", requestBody);

            HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(uri))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .timeout(Duration.ofSeconds(30))
                .build();

            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            log.trace("Response: {} {}", response.statusCode(), response.body());

            if (response.statusCode() != 200) {
                log.trace("Backend returned error status {}", response.statusCode());
                return ToolResult.error("Backend returned status " + response.statusCode());
            }

            // Parse JSON-RPC response
            JsonNode json = JSON.readTree(response.body());

            // Check for JSON-RPC error
            if (json.has("error")) {
                JsonNode error = json.get("error");
                String message = error.has("message") ? error.get("message").asText() : "Unknown error";
                return ToolResult.error(message);
            }

            // Extract result
            JsonNode result = json.get("result");
            if (result == null) {
                return ToolResult.error("No result in response");
            }

            // Get content[0].text
            JsonNode content = result.get("content");
            if (content == null || !content.isArray() || content.isEmpty()) {
                return ToolResult.error("No content in result");
            }

            JsonNode firstContent = content.get(0);
            String text = firstContent.has("text") ? firstContent.get("text").asText() : "";

            // Check isError flag
            boolean isError = result.has("isError") && result.get("isError").asBoolean();

            return isError ? ToolResult.error(text) : ToolResult.success(text);

        } catch (java.net.ConnectException e) {
            log.trace("Backend {} unreachable: {}", uri, e.getMessage());
            return ToolResult.error("I am on coffee break. Come later.");
        } catch (java.net.http.HttpTimeoutException e) {
            log.trace("Backend {} timeout: {}", uri, e.getMessage());
            return ToolResult.error("Backend is taking too long. Try again later.");
        } catch (Exception e) {
            log.trace("Error forwarding to {}: {}", uri, e.getMessage(), e);
            return ToolResult.error("I am on coffee break. Come later. (" + e.getMessage() + ")");
        }
    }
}
