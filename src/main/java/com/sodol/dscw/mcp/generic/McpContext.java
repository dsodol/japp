package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * An MCP context is an isolated MCP endpoint with its own tools and sessions.
 *
 * McpContext is data + operations:
 * - Holds tools, sessions, file transfer config
 * - Processes requests: callTool(), listTools(), createSession(), validateSession()
 * - Does NOT know about servers, HTTP, or infrastructure
 *
 * The server creates contexts and handles HTTP infrastructure.
 */
public class McpContext {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final String name;
    private final String path;
    private final String logName;

    // Per-context state (thread-safe for dynamic modification)
    private final Map<String, ToolEntry> tools = new ConcurrentHashMap<>();
    private final Map<String, String> sessions = new ConcurrentHashMap<>();

    // Statistics (thread-safe)
    private final AtomicLong requestCount = new AtomicLong(0);
    private volatile Instant lastRequestTime;

    // File transfer handler (optional, can be configured after construction)
    private McpFileTransferHandler fileTransferHandler;

    /**
     * Create a new MCP context without file transfer.
     *
     * @param name Context name (e.g., "redaktor")
     * @param path URL path (e.g., "/redaktor/mcp")
     * @param logName Log prefix for this context
     */
    public McpContext(String name, String path, String logName) {
        this(name, path, logName, null);
    }

    /**
     * Create a new MCP context with optional file transfer.
     *
     * @param name Context name (e.g., "redaktor")
     * @param path URL path (e.g., "/redaktor/mcp")
     * @param logName Log prefix for this context
     * @param fileTransferHandler Optional file transfer handler (may be null)
     */
    public McpContext(String name, String path, String logName, McpFileTransferHandler fileTransferHandler) {
        this.name = name;
        this.path = path;
        this.logName = logName;
        this.fileTransferHandler = fileTransferHandler;

        // Register file transfer tools if handler provided
        if (fileTransferHandler != null) {
            var downloadTool = fileTransferHandler.getDownloadUrlTool();
            addTool(downloadTool.factory(), downloadTool.schema());

            var uploadTool = fileTransferHandler.getUploadUrlTool();
            addTool(uploadTool.factory(), uploadTool.schema());

            log.info("[{}] File transfer enabled (2 tools)", logName);
        }
    }

    // ======================== Getters ========================

    public String getName() {
        return name;
    }

    public String getPath() {
        return path;
    }

    public String getLogName() {
        return logName;
    }

    // ======================== Tool Registration ========================

    /**
     * Register a tool with a factory and schema.
     * The factory is called for each tool invocation, creating a fresh instance.
     */
    public void addTool(Supplier<McpTool> factory, ToolSchema schema) {
        ToolEntry entry = new ToolEntry(factory, schema);
        tools.put(schema.name(), entry);
    }

    /**
     * Clear all registered tools.
     */
    public void clearTools() {
        tools.clear();
    }

    /**
     * Get registered tool names.
     */
    public Set<String> getToolNames() {
        return Collections.unmodifiableSet(tools.keySet());
    }

    // ======================== Request Processing ========================

    /**
     * Execute a tool call.
     *
     * @param toolName The tool to call
     * @param args JSON arguments for the tool
     * @return Tool execution result
     */
    public ToolResult callTool(String toolName, JsonNode args) {
        ToolEntry entry = tools.get(toolName);
        if (entry == null) {
            return ToolResult.error("Unknown tool: " + toolName);
        }
        return entry.execute(args);
    }

    /**
     * List all available tools with their schemas.
     */
    public List<ToolSchema> listTools() {
        return tools.values().stream()
            .map(ToolEntry::schema)
            .collect(Collectors.toList());
    }

    // ======================== Sessions ========================

    /**
     * Create a new session and return its ID.
     */
    public String createSession() {
        String sessionId = UUID.randomUUID().toString();
        sessions.put(sessionId, name);
        return sessionId;
    }

    /**
     * Validate that a session belongs to this context.
     */
    public boolean validateSession(String sessionId) {
        if (sessionId == null) return false;
        String contextName = sessions.get(sessionId);
        return name.equals(contextName);
    }

    // ======================== Statistics ========================

    /**
     * Get the number of active sessions.
     */
    public int getSessionCount() {
        return sessions.size();
    }

    /**
     * Get the total number of requests processed by this context.
     */
    public long getRequestCount() {
        return requestCount.get();
    }

    /**
     * Get the timestamp of the last request, or null if no requests yet.
     */
    public Instant getLastRequestTime() {
        return lastRequestTime;
    }

    /**
     * Increment the request counter and update last request time.
     * Called by McpEndpointHandler after processing a request.
     */
    public void incrementRequestCount() {
        requestCount.incrementAndGet();
        lastRequestTime = Instant.now();
    }

    // ======================== File Transfer ========================

    /**
     * Enable file transfer for this context.
     * Creates file transfer tools (get_file_download_url, get_file_upload_url).
     *
     * Note: The HTTP endpoints must be registered separately on the server.
     * This is automatically done when using McpServerStandalone.getOrCreateContext().
     *
     * @param pathValidator Validates and resolves virtual paths to real paths
     * @param listener Optional listener for transfer events (may be null)
     */
    public void enableFileTransfer(FilePathValidator pathValidator, FileTransferListener listener) {
        if (this.fileTransferHandler != null) {
            log.warn("[{}] File transfer already enabled", logName);
            return;
        }

        // Create handler with context's file endpoint prefix
        this.fileTransferHandler = new McpFileTransferHandler(
            null,  // settings not needed for tools (only for URL building which uses external URL)
            logName,
            pathValidator,
            listener,
            getFileEndpointPrefix()
        );

        // Register the tools
        var downloadTool = fileTransferHandler.getDownloadUrlTool();
        addTool(downloadTool.factory(), downloadTool.schema());

        var uploadTool = fileTransferHandler.getUploadUrlTool();
        addTool(uploadTool.factory(), uploadTool.schema());

        log.info("[{}] File transfer enabled (2 tools)", logName);
    }

    /**
     * Get the file transfer handler (may be null if not enabled).
     */
    public McpFileTransferHandler getFileTransferHandler() {
        return fileTransferHandler;
    }

    /**
     * Set external URL for file transfer (called after proxy registration).
     */
    public void setExternalUrl(String url) {
        if (fileTransferHandler != null) {
            fileTransferHandler.setExternalUrl(url);
        }
    }

    /**
     * Get the file endpoint prefix for this context.
     * e.g., "/mcp" -> "", "/redaktor/mcp" -> "/redaktor"
     */
    public String getFileEndpointPrefix() {
        if (path.equals("/mcp")) {
            return "";
        }
        if (path.endsWith("/mcp")) {
            return path.substring(0, path.length() - 4);
        }
        return path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }
}
