package com.sodol.dscw.mcp.tools.file_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.FileWriteTool;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistry;
import com.sodol.infra.SandboxViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

/**
 * Download a file from a URL and save to local path.
 * Follows redirects. Returns file size on success.
 */
public class WebgetTool extends McpTool implements FileWriteTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(30))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    @Override
    public String getToolName() { return "webget"; }

    @Override
    public List<String> getAffectedPaths() { return path != null ? List.of(path) : List.of(); }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode urlProp = props.putObject("url");
        urlProp.put("type", "string");
        urlProp.put("description", "URL to download from");

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Local file path to save to");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("url").add("path");

        return new ToolSchema("webget",
            "Download a file from a URL and save to local path. Follows redirects. Returns file size on success.",
            inputSchema, new ToolSchema.Hints(false, null, false, true));
    }

    private final SandboxRegistry registry;

    public WebgetTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("URL to download from")
    private String url;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Local file path to save to")
    private String path;

    @Override
    public ToolResult run() {
        log.trace("webget: url={}, path={}", url, path);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        try {
            Path realPath = registry.resolve(path);

            // Create parent directories if needed
            if (realPath.getParent() != null) {
                Files.createDirectories(realPath.getParent());
            }

            URI uri = URI.create(url);
            HttpRequest request = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofMinutes(5))
                .GET()
                .build();

            HttpResponse<InputStream> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofInputStream());

            int statusCode = response.statusCode();
            if (statusCode >= 400) {
                log.warn("webget: HTTP {} for {}", statusCode, url);
                return ToolResult.error("HTTP " + statusCode + " for " + url);
            }

            // Stream response body to file
            try (InputStream in = response.body()) {
                Files.copy(in, realPath, StandardCopyOption.REPLACE_EXISTING);
            }

            long size = Files.size(realPath);
            log.trace("webget: downloaded {} bytes to {}", size, path);

            notifyExecuted();
            return ToolResult.success("Downloaded " + size + " bytes to " + path);

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (IllegalArgumentException e) {
            log.warn("webget invalid URL: {}", e.getMessage());
            return ToolResult.error("Invalid URL: " + e.getMessage());
        } catch (Exception e) {
            log.error("webget error: {}", e.getMessage(), e);
            return ToolResult.error("Download error: " + e.getMessage());
        }
    }
}
