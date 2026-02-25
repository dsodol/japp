package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.EchoTool;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.AppLogger;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MCP Server implementing Streamable HTTP transport (protocol version 2025-03-26).
 *
 * <h2>Transport Model</h2>
 * <p>Streamable HTTP is a request/response transport:
 * <ul>
 *   <li>Client sends each JSON-RPC message as an HTTP POST</li>
 *   <li>Server responds to each POST with JSON (or optionally a stream)</li>
 *   <li>No persistent connections required</li>
 * </ul>
 *
 * <p>This differs from the deprecated HTTP+SSE transport (2024-11-05) which used
 * a persistent server-push connection. Streamable HTTP is simpler: one request,
 * one response.
 *
 * <h2>Endpoints</h2>
 * <ul>
 *   <li><b>POST /mcp</b> — All JSON-RPC requests (initialize, tools/list, tools/call)</li>
 *   <li><b>GET /mcp</b> — Backwards compatibility for older clients expecting
 *       the deprecated HTTP+SSE transport. Returns keepalive stream.</li>
 * </ul>
 *
 * <h2>Response Format</h2>
 * <p>POST responses use {@code Content-Type: application/json} with a single
 * JSON-RPC response object. Streaming responses are not currently implemented.
 *
 * <h2>Usage</h2>
 * <pre>
 * McpServerStandalone server = new McpServerStandalone(settings, "my-server", "1.0.0");
 * server.getOrCreateContext("").addTool(() -&gt; new EchoTool(), echoSchema);
 * server.start();
 * // ... later ...
 * server.stop();
 * server.start();  // Can restart
 * </pre>
 *
 * @see McpServerBackend for backend mode (registers with proxy)
 * @see McpServerProxy for proxy mode (accepts backend registrations)
 * @see McpServerStdio for stdio transport
 */
public class McpServerStandalone<S extends McpSettingsCfg> {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    static final ObjectMapper JSON = new ObjectMapper()
            .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);

    protected final S settings;
    protected final String serverName;
    protected final String serverVersion;
    protected final String instructions;
    protected final Path oauthConfigDirectory;      // null = in-memory mode
    protected final String oauthTokenFileName;
    protected ThreadFactory threadFactory;  // Not final - can be set before start()

    // Created in start(), null until then
    protected HttpServer httpServer;

    // Endpoints registered before start() — applied when HttpServer is created
    private final List<PendingEndpoint> pendingEndpoints = new ArrayList<>();
    private record PendingEndpoint(String path, HttpHandler handler) {}

    // Multi-context support (thread-safe for dynamic creation)
    protected final Map<String, McpContext> contexts = new ConcurrentHashMap<>();

    // Handlers
    protected final McpOAuthHandler oauthHandler;
    protected final McpHttpLoggingService loggingService;
    protected final McpEndpointHandler endpointHandler;

    // Statistics
    private Instant startTime;
    private boolean running = false;

    /**
     * Constructor without ThreadFactory — uses default daemon thread factory.
     * For standalone/CLI servers. OAuth tokens in-memory only.
     */
    public McpServerStandalone(S settings, String serverName, String serverVersion) {
        this(settings, serverName, serverVersion, null, null, null, defaultThreadFactory(serverName));
    }

    /**
     * Constructor with instructions but no ThreadFactory — uses default.
     * For standalone/CLI servers. OAuth tokens in-memory only.
     */
    public McpServerStandalone(S settings, String serverName, String serverVersion,
                               String instructions) {
        this(settings, serverName, serverVersion, instructions, null, null, defaultThreadFactory(serverName));
    }

    /**
     * Constructor with explicit ThreadFactory.
     * For UI-hosted servers that want DSThread tracking. OAuth tokens in-memory only.
     */
    public McpServerStandalone(S settings, String serverName, String serverVersion,
                               String instructions, ThreadFactory threadFactory) {
        this(settings, serverName, serverVersion, instructions, null, null, threadFactory);
    }

    /**
     * Full constructor with OAuth token persistence.
     *
     * @param oauthConfigDirectory Directory for OAuth token file, or null for in-memory mode
     * @param oauthTokenFileName   Filename for OAuth tokens (e.g., "mayak_oauth_tokens.json")
     */
    public McpServerStandalone(S settings, String serverName, String serverVersion,
                               String instructions, Path oauthConfigDirectory, String oauthTokenFileName,
                               ThreadFactory threadFactory) {
        this.settings = settings;
        this.serverName = serverName;
        this.serverVersion = serverVersion;
        this.instructions = instructions != null ? instructions : serverName + " MCP Server";
        this.oauthConfigDirectory = oauthConfigDirectory;
        this.oauthTokenFileName = oauthTokenFileName;
        this.threadFactory = threadFactory;

        // Create handlers (HttpServer created in start())
        this.oauthHandler = new McpOAuthHandler(settings, serverName, oauthConfigDirectory, oauthTokenFileName);
        this.loggingService = new McpHttpLoggingService(serverName);
        this.endpointHandler = new McpEndpointHandler(
            this, serverName, serverVersion, this.instructions,
            oauthHandler, loggingService, settings
        );
    }

    /**
     * Create a default ThreadFactory that produces named daemon threads.
     */
    private static ThreadFactory defaultThreadFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return r -> {
            Thread t = new Thread(r, prefix + "-" + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
    }

    /**
     * Set the ThreadFactory for creating server threads.
     * Must be called before start().
     * Use this when the factory cannot be provided at construction time.
     */
    public void setThreadFactory(ThreadFactory threadFactory) {
        if (running) {
            throw new IllegalStateException("Cannot set ThreadFactory after start()");
        }
        this.threadFactory = threadFactory;
    }

    // ======================== Context Management ========================

    /**
     * Get or create an MCP context by name.
     * Path is derived conventionally: "" → "/mcp", "foo" → "/foo/mcp".
     * HTTP endpoints are registered when start() is called.
     */
    public McpContext getOrCreateContext(String name) {
        return contexts.computeIfAbsent(name, n -> {
            String path = n.isEmpty() ? "/mcp" : "/" + n + "/mcp";
            String ctxLogName = n.isEmpty() ? serverName : serverName + ":" + n;
            McpContext ctx = new McpContext(n, path, ctxLogName);
            log.debug("[{}] Created MCP context '{}' at path {}", serverName, name, path);

            // If server already running, register HTTP endpoint immediately
            if (running && httpServer != null) {
                httpServer.createContext(path, ex -> endpointHandler.handleMcpRequest(ctx, ex));
                log.debug("[{}] Registered HTTP endpoint for context '{}' at {}", serverName, name, path);
            }

            return ctx;
        });
    }

    /**
     * Enable file transfer for a context.
     * HTTP endpoints are registered when start() is called.
     *
     * @param contextName The context name (use "" for default context)
     * @param pathValidator Validates paths and returns real filesystem paths
     * @param listener Optional listener for file transfer events
     */
    public void enableFileTransfer(String contextName, FilePathValidator pathValidator,
                                    FileTransferListener listener) {
        McpContext ctx = contexts.get(contextName);
        if (ctx == null) {
            throw new IllegalArgumentException("Context not found: " + contextName);
        }
        // Enable on context (adds tools); HTTP endpoints registered in start()
        ctx.enableFileTransfer(pathValidator, listener);
        log.debug("[{}] File transfer enabled for context '{}'", serverName, contextName);
    }

    /**
     * Get an existing context by name.
     * Returns null if context doesn't exist.
     */
    public McpContext getContext(String name) {
        return contexts.get(name);
    }

    /**
     * Get all contexts (unmodifiable view).
     */
    public Map<String, McpContext> getContexts() {
        return Collections.unmodifiableMap(contexts);
    }

    /**
     * Get the server start time, or null if not started.
     */
    public Instant getStartTime() {
        return startTime;
    }

    /**
     * Get the server name.
     */
    public String getServerName() {
        return serverName;
    }

    /**
     * Get the server's settings.
     */
    public S getSettings() {
        return settings;
    }

    /**
     * Get the endpoint handler (for context HTTP registration).
     */
    McpEndpointHandler getEndpointHandler() {
        return endpointHandler;
    }

    // ======================== Auth ========================

    /**
     * Check if authentication is enabled.
     * Subclasses can override (e.g., Backend returns false).
     */
    protected boolean isAuthEnabled() {
        return settings.isAuthEnabled();
    }

    // ======================== Listeners ========================

    /**
     * Set event listener for monitoring tool calls.
     */
    public void setEventListener(McpEventListener listener) {
        endpointHandler.setEventListener(listener);
    }

    /**
     * Set HTTP exchange listener for monitoring UI.
     */
    public void setHttpExchangeListener(HttpExchangeListener listener) {
        loggingService.setListener(listener);
    }

    /**
     * Enable or disable HTTP logging.
     */
    public void setHttpLoggingEnabled(boolean enabled) {
        loggingService.setEnabled(enabled);
    }

    /**
     * Set HTTP file logger.
     */
    public void setHttpFileLogger(Logger logger) {
        loggingService.setHttpFileLogger(logger);
    }

    // ======================== Endpoint Registration ========================

    /**
     * Register an HTTP endpoint. If server is running, registers immediately.
     * Otherwise, defers until start().
     * Subclasses use this to add custom endpoints (e.g., /_register in McpServerProxy).
     */
    protected void registerEndpoint(String path, HttpHandler handler) {
        if (httpServer != null && running) {
            httpServer.createContext(path, handler);
        } else {
            pendingEndpoints.add(new PendingEndpoint(path, handler));
        }
    }

    /**
     * Remove an HTTP endpoint. Only works if server is running.
     * Silently ignores if endpoint doesn't exist.
     * Also removes from pending list if not yet started.
     */
    protected void removeEndpoint(String path) {
        if (httpServer != null && running) {
            try {
                httpServer.removeContext(path);
            } catch (IllegalArgumentException ignored) {}
        }
        pendingEndpoints.removeIf(pe -> pe.path().equals(path));
    }

    // ======================== Lifecycle ========================

    /**
     * Start the MCP server.
     * Creates the HttpServer, registers all endpoints, and begins serving.
     * Can be called again after stop() to restart.
     */
    public void start() throws IOException {
        if (running) {
            log.warn("[{}] Already running", serverName);
            return;
        }

        // 1. Create HttpServer
        int port = settings.getMcpPort();
        httpServer = HttpServer.create(new InetSocketAddress("0.0.0.0", port), 0);

        // 2. Register MCP context endpoints
        for (McpContext ctx : contexts.values()) {
            httpServer.createContext(ctx.getPath(), ex -> endpointHandler.handleMcpRequest(ctx, ex));

            // File transfer endpoints if enabled
            McpFileTransferHandler ftHandler = ctx.getFileTransferHandler();
            if (ftHandler != null) {
                String prefix = ctx.getFileEndpointPrefix();
                httpServer.createContext(prefix + "/file/download", ftHandler::handleFileDownload);
                httpServer.createContext(prefix + "/file/upload", ftHandler::handleFileUpload);
            }
        }

        // 3. Register pending endpoints (from subclasses registered before start)
        for (PendingEndpoint pe : pendingEndpoints) {
            httpServer.createContext(pe.path(), pe.handler());
        }
        pendingEndpoints.clear();

        // 4. Register standard endpoints
        oauthHandler.load();  // Load persisted tokens (no-op if in-memory mode)
        oauthHandler.registerEndpoints(httpServer);
        httpServer.createContext("/_health", this::handleHealth);
        httpServer.createContext("/", this::handleUnknownPath);

        // 5. Set executor and start
        httpServer.setExecutor(Executors.newFixedThreadPool(10, threadFactory));
        httpServer.start();

        startTime = Instant.now();
        running = true;

        log.info("[{}] Started on port {}", serverName, port);
        log.info("[{}] Auth: {}", serverName, isAuthEnabled() ? "ENABLED" : "DISABLED");
        for (McpContext ctx : contexts.values()) {
            log.info("[{}] Context '{}' at {}: {} tools",
                serverName, ctx.getName(), ctx.getPath(), ctx.getToolNames().size());
        }
    }

    /**
     * Stop the MCP server.
     * Releases the HttpServer; can restart with start().
     */
    public void stop() {
        if (!running || httpServer == null) {
            return;
        }
        httpServer.stop(0);
        httpServer = null;  // Release for GC
        running = false;
        log.info("[{}] Stopped", serverName);
    }

    /**
     * Check if the server is currently running.
     */
    public boolean isRunning() {
        return running;
    }

    // ======================== Simple Endpoints ========================

    private void handleHealth(HttpExchange ex) throws IOException {
        ex.sendResponseHeaders(200, 0);
        ex.close();
    }

    private void handleUnknownPath(HttpExchange ex) throws IOException {
        String body = "POST".equals(ex.getRequestMethod())
            ? new String(ex.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
            : null;
        loggingService.logRequest(ex, body);
        loggingService.logResponse(ex, 404, null);
        ex.sendResponseHeaders(404, -1);
        ex.close();
    }

    // ======================== Tool Schemas ========================

    /**
     * Create the standard echo tool schema.
     * Utility method for subclasses.
     */
/*
    public static ToolSchema createEchoSchema() {
        ObjectNode props = JSON.createObjectNode();
        ObjectNode messageProp = props.putObject("message");
        messageProp.put("type", "string");
        messageProp.put("description", "The message to echo back");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("message");

        return new ToolSchema("echo", "Echoes back the provided message", inputSchema);
    }
*/

    // ======================== Main ========================

    /**
     * Run a standalone test server with echo tools on /mcp and /test/mcp.
     * Initializes logging to TRACE level. Blocks until interrupted.
     */
    public static void runStandaloneTest() {
        Path wd = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");
        AppLogger.initialize(wd, McpServerStandalone.class);  // File only, no console

        try {
            // Create settings with OAuth enabled
            McpSettingsCfg settings = new McpSettingsCfg() {
                @Override
                public int getMcpPort() { return 8080; }
                @Override
                public boolean isAuthEnabled() { return true; }
            };

            // Create server
            McpServerStandalone server = new McpServerStandalone<>(
                settings,
                "MCP-Standalone",
                "1.0.0",
                "Standalone MCP server with echo tools"
            );

            // Explicitly create default context at /mcp
            McpContext defaultCtx = server.getOrCreateContext("");
            defaultCtx.addTool(EchoTool::new, EchoTool.schema());

            // Explicitly create test context at /test/mcp
            McpContext testCtx = server.getOrCreateContext("test");
            testCtx.addTool(EchoTool::new, EchoTool.schema());

            // Start server
            log.info("Starting MCP Server on port {}", settings.getMcpPort());
            server.start();
            log.info("Server running. Press Ctrl+C to stop.");

            // Keep running until interrupted
            Thread.currentThread().join();

        } catch (Exception e) {
            log.error("Failed to start MCP server: {}", e.getMessage(), e);
            System.exit(1);
        }
    }

    public static void main(String[] args) {
        runStandaloneTest();
    }
}
