package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * File transfer handler for MCP servers.
 * Provides time-limited URL generation for file downloads and uploads.
 * Tokens are valid for 5 minutes and can be used multiple times within that window.
 *
 * Endpoints:
 * - GET /file/download/{token}?path={virtualPath}
 * - POST /file/upload/{token}?path={virtualPath}
 *
 * Tools:
 * - get_file_download_url
 * - get_file_upload_url
 */
public class McpFileTransferHandler {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final long TOKEN_EXPIRY_MINUTES = 5;

    private final McpSettingsCfg settings;
    private final String logName;
    private final FilePathValidator pathValidator;
    private final FileTransferListener listener;
    private final String fileEndpointPrefix;  // e.g., "" for default, "/redaktor" for redaktor context

    // Token storage
    private final Map<String, FileToken> fileTokens = new ConcurrentHashMap<>();

    // External URL for building download/upload URLs (set by server after Mayak registration)
    private String externalUrl;

    private record FileToken(String virtualPath, Path realPath, Instant expiry, boolean isUpload) {}

    public McpFileTransferHandler(McpSettingsCfg settings, String logName,
                                  FilePathValidator pathValidator,
                                  FileTransferListener listener) {
        this(settings, logName, pathValidator, listener, "");
    }

    public McpFileTransferHandler(McpSettingsCfg settings, String logName,
                                  FilePathValidator pathValidator,
                                  FileTransferListener listener,
                                  String fileEndpointPrefix) {
        this.settings = settings;
        this.logName = logName;
        this.pathValidator = pathValidator;
        this.listener = listener;
        this.fileEndpointPrefix = fileEndpointPrefix;
    }

    /**
     * Get the file endpoint prefix (e.g., "/redaktor" for context at "/redaktor/mcp").
     */
    public String getFileEndpointPrefix() {
        return fileEndpointPrefix;
    }

    /**
     * Set external URL (called by server after Mayak registration).
     */
    public void setExternalUrl(String url) {
        this.externalUrl = url;
    }

    /**
     * Register HTTP endpoints with the server.
     */
    public void registerEndpoints(HttpServer server) {
        server.createContext("/file/download", this::handleFileDownload);
        server.createContext("/file/upload", this::handleFileUpload);
    }

    /**
     * Get the download URL tool factory and schema.
     */
    public ToolRegistration getDownloadUrlTool() {
        return new ToolRegistration(
            () -> new GetFileDownloadUrlTool(),
            downloadUrlToolSchema()
        );
    }

    /**
     * Get the upload URL tool factory and schema.
     */
    public ToolRegistration getUploadUrlTool() {
        return new ToolRegistration(
            () -> new GetFileUploadUrlTool(),
            uploadUrlToolSchema()
        );
    }

    /**
     * Tool registration data (factory + schema).
     */
    public record ToolRegistration(Supplier<McpTool> factory, ToolSchema schema) {}

    // ======================== HTTP Endpoints ========================

    /**
     * Handle file download request.
     * Package-private for use by McpContext.
     */
    void handleFileDownload(HttpExchange ex) throws IOException {
        // Handle CORS preflight
        if ("OPTIONS".equals(ex.getRequestMethod())) {
            addCorsHeaders(ex);
            ex.sendResponseHeaders(200, -1);
            ex.close();
            return;
        }

        boolean isHead = "HEAD".equals(ex.getRequestMethod());
        if (!"GET".equals(ex.getRequestMethod()) && !isHead) {
            ex.sendResponseHeaders(405, -1);
            ex.close();
            return;
        }

        // Extract token from path: .../file/download/{token}
        // Token is always the last path segment
        String path = ex.getRequestURI().getPath();
        String token = path.substring(path.lastIndexOf('/') + 1);
        if (token.isEmpty()) {
            sendPlainError(ex, 400, "Missing token in path");
            return;
        }

        // Extract virtual path from query
        Map<String, String> query = parseQuery(ex.getRequestURI().getQuery());
        String virtualPath = query.get("path");
        if (virtualPath == null) {
            sendPlainError(ex, 400, "Missing path parameter");
            return;
        }

        // Validate token
        FileToken fileToken = fileTokens.get(token);
        if (fileToken == null) {
            sendPlainError(ex, 401, "Unauthorized");
            return;
        }
        if (fileToken.expiry().isBefore(Instant.now())) {
            fileTokens.remove(token);
            sendPlainError(ex, 401, "Unauthorized");
            return;
        }
        if (fileToken.isUpload()) {
            sendPlainError(ex, 401, "Unauthorized");
            return;
        }
        if (!fileToken.virtualPath().equals(virtualPath)) {
            sendPlainError(ex, 401, "Unauthorized");
            return;
        }

        // Stream file (or just headers for HEAD)
        Path realPath = fileToken.realPath();
        try {
            String filename = realPath.getFileName().toString();
            addCorsHeaders(ex);
            ex.getResponseHeaders().add("Content-Type", "application/octet-stream");
            ex.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"" + filename + "\"");

            if (isHead) {
                // HEAD: return headers only, don't invalidate token
                long fileSize = Files.size(realPath);
                ex.getResponseHeaders().add("Content-Length", String.valueOf(fileSize));
                ex.sendResponseHeaders(200, -1);
                ex.close();
                log.info("[{}] HEAD request for file: {} ({} bytes)", logName, virtualPath, fileSize);
            } else {
                // GET: send file content, invalidate token
                byte[] content = Files.readAllBytes(realPath);
                ex.sendResponseHeaders(200, content.length);
                ex.getResponseBody().write(content);
                ex.close();

                // Invalidate token after successful download
                fileTokens.remove(token);

                if (listener != null) {
                    listener.onDownload(virtualPath, realPath, content.length);
                }
                log.info("[{}] File downloaded: {} ({} bytes)", logName, virtualPath, content.length);
            }

        } catch (IOException e) {
            log.error("[{}] Failed to read file: {}", logName, e.getMessage());
            sendPlainError(ex, 500, "Failed to read file: " + e.getMessage());
        }
    }

    /**
     * Handle file upload request.
     * Package-private for use by McpContext.
     */
    void handleFileUpload(HttpExchange ex) throws IOException {
        // Handle CORS preflight
        if ("OPTIONS".equals(ex.getRequestMethod())) {
            addCorsHeaders(ex);
            ex.sendResponseHeaders(200, -1);
            ex.close();
            return;
        }

        if (!"POST".equals(ex.getRequestMethod())) {
            ex.sendResponseHeaders(405, -1);
            ex.close();
            return;
        }

        // Extract token from path: .../file/upload/{token}
        // Token is always the last path segment
        String path = ex.getRequestURI().getPath();
        String token = path.substring(path.lastIndexOf('/') + 1);
        if (token.isEmpty()) {
            sendPlainError(ex, 400, "Missing token in path");
            return;
        }

        // Extract virtual path from query
        Map<String, String> query = parseQuery(ex.getRequestURI().getQuery());
        String virtualPath = query.get("path");
        if (virtualPath == null) {
            sendPlainError(ex, 400, "Missing path parameter");
            return;
        }

        // Validate token
        FileToken fileToken = fileTokens.get(token);
        if (fileToken == null) {
            sendPlainError(ex, 401, "Unauthorized");
            return;
        }
        if (fileToken.expiry().isBefore(Instant.now())) {
            fileTokens.remove(token);
            sendPlainError(ex, 401, "Unauthorized");
            return;
        }
        if (!fileToken.isUpload()) {
            sendPlainError(ex, 401, "Unauthorized");
            return;
        }
        if (!fileToken.virtualPath().equals(virtualPath)) {
            sendPlainError(ex, 401, "Unauthorized");
            return;
        }

        // Write file
        Path realPath = fileToken.realPath();
        try {
            Files.createDirectories(realPath.getParent());
            byte[] content = ex.getRequestBody().readAllBytes();
            Files.write(realPath, content);

            // Invalidate token after successful upload
            fileTokens.remove(token);

            addCorsHeaders(ex);
            ex.sendResponseHeaders(200, 0);
            ex.close();

            if (listener != null) {
                listener.onUpload(virtualPath, realPath, content.length);
            }
            log.info("[{}] File uploaded: {} ({} bytes)", logName, virtualPath, content.length);

        } catch (IOException e) {
            log.error("[{}] Failed to write file: {}", logName, e.getMessage());
            sendPlainError(ex, 500, "Failed to write file: " + e.getMessage());
        }
    }

    // ======================== MCP Tools ========================

    private class GetFileDownloadUrlTool extends McpTool {
        @JsonProperty(required = true)
        @JsonPropertyDescription("Virtual path to the file (e.g., /docs/report.pdf)")
        private String path;

        GetFileDownloadUrlTool() {
            super(null);  // No listener needed for file transfer tools
        }

        @Override
        public String getToolName() {
            return "get_file_download_url";
        }

        @Override
        public ToolResult run() {
            if (path == null || path.isEmpty()) {
                return ToolResult.error("Path is required");
            }
            try {
                Path realPath = pathValidator.validateAndResolve(path, false);
                if (!Files.exists(realPath)) {
                    return ToolResult.error("File not found: " + path);
                }
                if (!Files.isRegularFile(realPath)) {
                    return ToolResult.error("Not a file: " + path);
                }

                String token = generateFileToken(path, realPath, false);
                String url = buildFileUrl("/file/download", token, path);

                return ToolResult.success("Download URL (valid for 5 minutes):\n" + url);

            } catch (Exception e) {
                return ToolResult.error(e.getMessage());
            }
        }
    }

    private class GetFileUploadUrlTool extends McpTool {
        @JsonProperty(required = true)
        @JsonPropertyDescription("Virtual path for the new file (e.g., /docs/new_report.pdf)")
        private String path;

        GetFileUploadUrlTool() {
            super(null);  // No listener needed for file transfer tools
        }

        @Override
        public String getToolName() {
            return "get_file_upload_url";
        }

        @Override
        public ToolResult run() {
            if (path == null || path.isEmpty()) {
                return ToolResult.error("Path is required");
            }
            try {
                Path realPath = pathValidator.validateAndResolve(path, true);

                String token = generateFileToken(path, realPath, true);
                String url = buildFileUrl("/file/upload", token, path);

                return ToolResult.success("Upload URL (valid for 5 minutes):\n" + url +
                    "\n\nPOST the file content to this URL.");

            } catch (Exception e) {
                return ToolResult.error(e.getMessage());
            }
        }
    }

    // ======================== Tool Schemas ========================

    private ToolSchema downloadUrlToolSchema() {
        ObjectNode props = JSON.createObjectNode();
        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Virtual path to the file (e.g., /docs/report.pdf)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("get_file_download_url",
            "Get a URL to download a file. The URL expires after 5 minutes.",
            inputSchema);
    }

    private ToolSchema uploadUrlToolSchema() {
        ObjectNode props = JSON.createObjectNode();
        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Virtual path for the new file (e.g., /docs/new_report.pdf)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("get_file_upload_url",
            "Get a URL to upload a file. POST the file content to this URL. " +
            "The URL expires after 5 minutes. Parent directories are created automatically.",
            inputSchema);
    }

    // ======================== Utilities ========================

    private String generateFileToken(String virtualPath, Path realPath, boolean isUpload) {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expiry = Instant.now().plusSeconds(TOKEN_EXPIRY_MINUTES * 60);
        fileTokens.put(token, new FileToken(virtualPath, realPath, expiry, isUpload));
        return token;
    }

    private String buildFileUrl(String endpoint, String token, String virtualPath) {
        String baseUrl = (externalUrl != null)
            ? externalUrl
            : "http://localhost:" + settings.getMcpPort();
        // endpoint is "/file/download" or "/file/upload", prefix is e.g., "/redaktor" for non-default contexts
        return baseUrl + fileEndpointPrefix + endpoint + "/" + token + "?path=" + URLEncoder.encode(virtualPath, StandardCharsets.UTF_8);
    }

    private void addCorsHeaders(HttpExchange ex) {
        ex.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, HEAD, POST, OPTIONS");
        ex.getResponseHeaders().add("Access-Control-Allow-Headers", "*");
    }

    private void sendPlainError(HttpExchange ex, int status, String message) throws IOException {
        byte[] bytes = message.getBytes(StandardCharsets.UTF_8);
        addCorsHeaders(ex);
        ex.getResponseHeaders().add("Content-Type", "text/plain");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    private Map<String, String> parseQuery(String query) {
        if (query == null || query.isEmpty()) return Map.of();
        Map<String, String> result = new HashMap<>();
        for (String param : query.split("&")) {
            String[] pair = param.split("=", 2);
            if (pair.length == 2) {
                result.put(
                    URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                    URLDecoder.decode(pair[1], StandardCharsets.UTF_8)
                );
            }
        }
        return result;
    }

}
