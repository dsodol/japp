package com.sodol.dscw.mcp.tools.env_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.function.Consumer;

/**
 * Make an HTTP request and return the response.
 */
public class HttpRequestTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "http_request"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode urlProp = props.putObject("url");
        urlProp.put("type", "string");
        urlProp.put("description", "The URL to request");

        ObjectNode methodProp = props.putObject("method");
        methodProp.put("type", "string");
        methodProp.put("description", "HTTP method: GET or POST (default: GET)");

        ObjectNode headersProp = props.putObject("headers");
        headersProp.put("type", "string");
        headersProp.put("description", "Request headers as JSON object");

        ObjectNode bodyProp = props.putObject("body");
        bodyProp.put("type", "string");
        bodyProp.put("description", "Request body for POST requests");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("url");

        return new ToolSchema("http_request",
            "Makes an HTTP request and returns the response. Supports GET and POST methods with custom headers and request body. Returns JSON with status code, response headers, and body.",
            inputSchema, new ToolSchema.Hints(false, null, false, true));
    }

    public HttpRequestTool(Consumer<McpTool> onExecuted) {
        super(onExecuted);
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("The URL to request")
    private String url;

    @JsonProperty
    @JsonPropertyDescription("HTTP method: GET or POST (default: GET)")
    private String method;

    @JsonProperty
    @JsonPropertyDescription("Request headers as JSON object")
    private String headers;

    @JsonProperty
    @JsonPropertyDescription("Request body for POST requests")
    private String body;

    @Override
    public ToolResult run() {
        log.trace("http_request: url={}, method={}", url, method);

        try {
            HttpClient client = HttpClient.newHttpClient();

            HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url));

            // Set method and body
            String httpMethod = method != null ? method : "GET";
            if ("POST".equalsIgnoreCase(httpMethod)) {
                builder.POST(body != null ? HttpRequest.BodyPublishers.ofString(body)
                                          : HttpRequest.BodyPublishers.noBody());
            } else {
                builder.GET();
            }

            // Add headers if provided
            if (headers != null) {
                JsonNode headersNode = JSON.readTree(headers);
                headersNode.properties().forEach(entry ->
                    builder.header(entry.getKey(), entry.getValue().asText()));
            }

            HttpResponse<String> response = client.send(builder.build(),
                HttpResponse.BodyHandlers.ofString());

            // Build response JSON
            ObjectNode result = JSON.createObjectNode();
            result.put("status", response.statusCode());

            ObjectNode respHeaders = JSON.createObjectNode();
            response.headers().map().forEach((k, v) ->
                respHeaders.put(k, String.join(", ", v)));
            result.set("headers", respHeaders);

            result.put("body", response.body());

            log.debug("http_request: status={}", response.statusCode());
            notifyExecuted();
            return ToolResult.success(JSON.writeValueAsString(result));

        } catch (Exception e) {
            log.error("http_request error: {}", e.getMessage(), e);
            return ToolResult.error("http_request error: " + e.getMessage());
        }
    }
}
