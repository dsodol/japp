package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.infra.AppLogger;
import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.core.BlockWithOwnHeight;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.TextBlock;
import com.sodol.japp.dsml.core.TextRun;
import com.sodol.japp.dsml.dsml_parser.DSML_Parser;
import com.sodol.japp.dsml.struct.DsmlStructDocument;
import com.sodol.japp.ui.FontStyle;
import com.sodol.japp.ui.GdiOffscreenDrawingSurface;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Headless DSML Editor - HTTP API for testing DSML editor functionality.
 * <p>
 * Provides endpoints for:
 * - Document management (new, load, export)
 * - Mouse input simulation (click, drag, double-click)
 * - Keyboard input simulation (keys, text typing with Unicode)
 * - Selection and style operations
 * - Screenshot capture with scrollbars and status bar
 * <p>
 * Run via: runJavaUtilityClassWithoutCompilation
 */
public class HeadlessDsmlEditor {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // =========================================================================
    // Constants
    // =========================================================================

    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");
    private static final int DEFAULT_PORT = 9080;
    private static final int DEFAULT_WIDTH = 800;
    private static final int DEFAULT_HEIGHT = 600;
    private static final int SCROLLBAR_WIDTH = 16;
    private static final int STATUSBAR_HEIGHT = 24;

    // =========================================================================
    // State
    // =========================================================================

    private static Path runOutputDir;
    private static HttpServer server;
    private static ExecutorService executor;
    private static volatile boolean running = true;

    // Document state
    private static GdiOffscreenDrawingSurface surface;
    private static DsmlStructDocument document;
    private static int screenshotCounter = 0;

    // Viewport state
    private static int viewportWidth = DEFAULT_WIDTH;
    private static int viewportHeight = DEFAULT_HEIGHT;
    private static int scrollX = 0;
    private static int scrollY = 0;

    // Font for status bar
    private static FontStyle statusFont;
    private static GdiOffscreenDrawingSurface.FontRef statusFontRef;

    // JSON mapper
    private static final ObjectMapper mapper = new ObjectMapper();

    // =========================================================================
    // Main Entry Point
    // =========================================================================

    public static void main(String[] args) throws Exception {
        initRun();
        startServer();

        log.info("HeadlessDsmlEditor running. Use /api/shutdown to stop.");

        // Keep running until shutdown
        while (running) {
            Thread.sleep(100);
        }

        log.info("Shutting down...");
        stopServer();
        cleanup();
        log.info("Shutdown complete.");
    }

    // =========================================================================
    // Initialization
    // =========================================================================

    private static void initRun() throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, MethodHandles.lookup().lookupClass(), Level.INFO);

        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss"));
        runOutputDir = WORKING_DIR.resolve("test_reports")
                .resolve("HeadlessDsmlEditor")
                .resolve(timestamp);
        Files.createDirectories(runOutputDir);

        log.info("Run output dir: {}", runOutputDir);

        // Initialize drawing surface
        surface = GdiOffscreenDrawingSurface.create(DEFAULT_WIDTH, DEFAULT_HEIGHT);

        // Register status bar font
        statusFont = new FontStyle("Consolas", 11);
        statusFontRef = surface.registerFont(statusFont);

        log.info("Drawing surface initialized: {}x{}", DEFAULT_WIDTH, DEFAULT_HEIGHT);
    }

    private static void cleanup() {
        if (surface != null) {
            surface.dispose();
            surface = null;
        }
    }

    // =========================================================================
    // HTTP Server Lifecycle
    // =========================================================================

    private static void startServer() throws IOException {
        final int MAX_ATTEMPTS = 100;
        int port = DEFAULT_PORT;

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            int actualPort = port + attempt;
            try {
                server = HttpServer.create(new InetSocketAddress("localhost", actualPort), 0);

                AtomicInteger counter = new AtomicInteger(1);
                executor = Executors.newFixedThreadPool(2, r -> {
                    Thread t = new Thread(r, "HeadlessDsml-" + counter.getAndIncrement());
                    t.setDaemon(true);
                    return t;
                });
                server.setExecutor(executor);

                // Register endpoints
                // Phase 1: Infrastructure
                server.createContext("/api/status", HeadlessDsmlEditor::handleStatus);
                server.createContext("/api/shutdown", HeadlessDsmlEditor::handleShutdown);

                // Phase 2: Document management
                server.createContext("/api/document/new", HeadlessDsmlEditor::handleDocumentNew);
                server.createContext("/api/document/load/html", HeadlessDsmlEditor::handleDocumentLoadHtml);
                server.createContext("/api/document/load/file", HeadlessDsmlEditor::handleDocumentLoadFile);
                server.createContext("/api/document/html", HeadlessDsmlEditor::handleDocumentHtml);
                server.createContext("/api/document/state", HeadlessDsmlEditor::handleDocumentState);

                // Phase 3: Viewport control
                server.createContext("/api/viewport/resize", HeadlessDsmlEditor::handleViewportResize);
                server.createContext("/api/viewport/scroll", HeadlessDsmlEditor::handleViewportScroll);
                server.createContext("/api/viewport", HeadlessDsmlEditor::handleViewportGet);

                // Phase 4: Mouse input
                server.createContext("/api/input/click", HeadlessDsmlEditor::handleInputClick);
                server.createContext("/api/input/drag", HeadlessDsmlEditor::handleInputDrag);
                server.createContext("/api/input/doubleclick", HeadlessDsmlEditor::handleInputDoubleClick);

                // Phase 5: Keyboard input
                server.createContext("/api/input/key", HeadlessDsmlEditor::handleInputKey);
                server.createContext("/api/input/type", HeadlessDsmlEditor::handleInputType);

                // Query endpoint - for test setup (get coords before clicking)
                server.createContext("/api/query/charbox", HeadlessDsmlEditor::handleQueryCharbox);

                // Phase 7: Screenshot
                server.createContext("/api/screenshot", HeadlessDsmlEditor::handleScreenshot);

                // Fallback
                server.createContext("/", HeadlessDsmlEditor::handleNotFound);

                server.start();
                log.info("HTTP server started on port {}", actualPort);
                return;

            } catch (java.net.BindException e) {
                log.debug("Port {} in use, trying next", actualPort);
            }
        }

        throw new IOException("No available port in range " + port + "-" + (port + MAX_ATTEMPTS - 1));
    }

    private static void stopServer() {
        if (server != null) {
            server.stop(0);
            log.info("HTTP server stopped");
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    // =========================================================================
    // HTTP Helpers
    // =========================================================================

    private static void sendResponse(HttpExchange exchange, int code, String body) throws IOException {
        log.trace("Response [{}]: {}", code, body);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String successResponse(Object data) {
        try {
            String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss.SSS"));
            ObjectNode root = mapper.createObjectNode();
            root.put("success", true);
            root.put("time", time);
            root.set("data", mapper.valueToTree(data));
            return mapper.writeValueAsString(root);
        } catch (Exception e) {
            return "{\"success\":false,\"error\":\"Failed to serialize response\"}";
        }
    }

    private static String errorResponse(String message) {
        try {
            String time = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss.SSS"));
            ObjectNode root = mapper.createObjectNode();
            root.put("success", false);
            root.put("time", time);
            root.put("error", message);
            return mapper.writeValueAsString(root);
        } catch (Exception e) {
            return "{\"success\":false,\"error\":\"" + message.replace("\"", "'") + "\"}";
        }
    }

    private static boolean requireMethod(HttpExchange exchange, String method) throws IOException {
        log.trace("Request: {} {}", exchange.getRequestMethod(), exchange.getRequestURI());
        if (!exchange.getRequestMethod().equals(method)) {
            sendResponse(exchange, 405, errorResponse("Method not allowed"));
            return false;
        }
        return true;
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            String body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            if (!body.isEmpty()) {
                log.trace("Request body: {}", body);
            }
            return body;
        }
    }

    private static JsonNode parseBody(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        if (body.isEmpty()) {
            return mapper.createObjectNode();
        }
        return mapper.readTree(body);
    }

    // =========================================================================
    // Document Operations
    // =========================================================================

    private static void recalcDocument() {
        if (document == null) return;
        document.calcDimensions();
    }

    private static void ensureDocument() throws IOException {
        if (document == null) {
            throw new IOException("No document loaded");
        }
    }

    // =========================================================================
    // Phase 1: Infrastructure Endpoints
    // =========================================================================

    private static void handleStatus(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) return;

        sendResponse(exchange, 200, successResponse(Map.of(
                "running", true,
                "documentLoaded", document != null,
                "viewport", Map.of(
                        "width", viewportWidth,
                        "height", viewportHeight
                ),
                "outputDir", runOutputDir.toString()
        )));
    }

    private static void handleShutdown(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        sendResponse(exchange, 200, successResponse(Map.of("shutdown", true)));
        running = false;
    }

    // =========================================================================
    // Phase 2: Document Management Endpoints
    // =========================================================================

    private static void handleDocumentNew(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            document = new DsmlStructDocument(surface);
            document.initNewEmptyDocument();
            recalcDocument();

            sendResponse(exchange, 200, successResponse(Map.of(
                    "created", true,
                    "width", document.getOuterArea().getWidth(),
                    "height", document.getOuterArea().getHeight(),
                    "paragraphs", document.getChildren().size()
            )));
        } catch (Exception e) {
            log.error("Failed to create document", e);
            sendResponse(exchange, 500, errorResponse("Failed to create document: " + e.getMessage()));
        }
    }

    private static void handleDocumentLoadHtml(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            JsonNode body = parseBody(exchange);
            String html = body.has("html") ? body.get("html").asText() : null;

            if (html == null || html.isEmpty()) {
                sendResponse(exchange, 400, errorResponse("Missing 'html' field"));
                return;
            }

            document = new DsmlStructDocument(surface);
            DSML_Parser.parse(html, document);
            recalcDocument();

            sendResponse(exchange, 200, successResponse(Map.of(
                    "loaded", true,
                    "width", document.getOuterArea().getWidth(),
                    "height", document.getOuterArea().getHeight(),
                    "paragraphs", document.getChildren().size()
            )));
        } catch (Exception e) {
            log.error("Failed to load HTML", e);
            sendResponse(exchange, 400, errorResponse("Failed to parse HTML: " + e.getMessage()));
        }
    }

    private static void handleDocumentLoadFile(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            JsonNode body = parseBody(exchange);
            String pathStr = body.has("path") ? body.get("path").asText() : null;

            if (pathStr == null || pathStr.isEmpty()) {
                sendResponse(exchange, 400, errorResponse("Missing 'path' field"));
                return;
            }

            Path path = Path.of(pathStr);
            if (!Files.exists(path)) {
                sendResponse(exchange, 404, errorResponse("File not found: " + pathStr));
                return;
            }

            String html = Files.readString(path);
            document = new DsmlStructDocument(surface);
            DSML_Parser.parse(html, document);
            recalcDocument();

            sendResponse(exchange, 200, successResponse(Map.of(
                    "loaded", true,
                    "path", pathStr,
                    "width", document.getOuterArea().getWidth(),
                    "height", document.getOuterArea().getHeight(),
                    "paragraphs", document.getChildren().size()
            )));
        } catch (Exception e) {
            log.error("Failed to load file", e);
            sendResponse(exchange, 400, errorResponse("Failed to load file: " + e.getMessage()));
        }
    }

    private static void handleDocumentHtml(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) return;

        try {
            ensureDocument();
            String html = document.toHtml();
            sendResponse(exchange, 200, successResponse(Map.of("html", html)));
        } catch (Exception e) {
            sendResponse(exchange, 400, errorResponse(e.getMessage()));
        }
    }

    private static void handleDocumentState(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) return;

        try {
            ensureDocument();

            // Only expose public boolean flags and dimensions
            sendResponse(exchange, 200, successResponse(Map.of(
                    "canUndo", document.canUndo(),
                    "isDirty", document.isDirty(),
                    "hasSelection", !document.getSelectedText().isEmpty(),
                    "width", document.getOuterArea().getWidth(),
                    "height", document.getOuterArea().getHeight()
            )));
        } catch (Exception e) {
            sendResponse(exchange, 400, errorResponse(e.getMessage()));
        }
    }

    // =========================================================================
    // Phase 3: Viewport Control Endpoints
    // =========================================================================

    private static void handleViewportResize(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            JsonNode body = parseBody(exchange);
            int width = body.has("width") ? body.get("width").asInt() : viewportWidth;
            int height = body.has("height") ? body.get("height").asInt() : viewportHeight;

            if (width < 100 || height < 100) {
                sendResponse(exchange, 400, errorResponse("Viewport must be at least 100x100"));
                return;
            }

            viewportWidth = width;
            viewportHeight = height;

            // Resize surface to accommodate viewport + scrollbars + status bar
            int totalWidth = viewportWidth + SCROLLBAR_WIDTH;
            int totalHeight = viewportHeight + SCROLLBAR_WIDTH + STATUSBAR_HEIGHT;
            surface.resize(totalWidth, totalHeight);

            if (document != null) {
                recalcDocument();
            }

            sendResponse(exchange, 200, successResponse(Map.of(
                    "width", viewportWidth,
                    "height", viewportHeight
            )));
        } catch (Exception e) {
            sendResponse(exchange, 400, errorResponse("Failed to resize: " + e.getMessage()));
        }
    }

    private static void handleViewportScroll(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            JsonNode body = parseBody(exchange);
            int x = body.has("x") ? body.get("x").asInt() : scrollX;
            int y = body.has("y") ? body.get("y").asInt() : scrollY;

            scrollX = Math.max(0, x);
            scrollY = Math.max(0, y);

            sendResponse(exchange, 200, successResponse(Map.of(
                    "scrollX", scrollX,
                    "scrollY", scrollY
            )));
        } catch (Exception e) {
            sendResponse(exchange, 400, errorResponse("Failed to scroll: " + e.getMessage()));
        }
    }

    private static void handleViewportGet(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) return;

        ObjectNode data = mapper.createObjectNode();
        data.put("viewportWidth", viewportWidth);
        data.put("viewportHeight", viewportHeight);
        data.put("scrollX", scrollX);
        data.put("scrollY", scrollY);

        if (document != null) {
            data.put("documentWidth", document.getOuterArea().getWidth());
            data.put("documentHeight", document.getOuterArea().getHeight());
        }

        sendResponse(exchange, 200, successResponse(data));
    }

    // =========================================================================
    // Phase 4: Mouse Input Endpoints
    // =========================================================================

    private static void handleInputClick(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            ensureDocument();
            JsonNode body = parseBody(exchange);

            int x = body.has("x") ? body.get("x").asInt() : 0;
            int y = body.has("y") ? body.get("y").asInt() : 0;

            document.onClickAt(x, y);
            recalcDocument();

            // Just confirmation - verify caret position via screenshot
            sendResponse(exchange, 200, successResponse(Map.of("clicked", true)));
        } catch (Exception e) {
            sendResponse(exchange, 400, errorResponse(e.getMessage()));
        }
    }

    private static void handleInputDrag(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            ensureDocument();
            JsonNode body = parseBody(exchange);

            int x = body.has("x") ? body.get("x").asInt() : 0;
            int y = body.has("y") ? body.get("y").asInt() : 0;

            document.onDragTo(x, y);
            recalcDocument();

            // Just confirmation - verify selection via /api/selection or screenshot
            sendResponse(exchange, 200, successResponse(Map.of("dragged", true)));
        } catch (Exception e) {
            sendResponse(exchange, 400, errorResponse(e.getMessage()));
        }
    }

    private static void handleInputDoubleClick(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            ensureDocument();
            JsonNode body = parseBody(exchange);

            int x = body.has("x") ? body.get("x").asInt() : 0;
            int y = body.has("y") ? body.get("y").asInt() : 0;

            document.onDoubleClickAt(x, y);
            recalcDocument();

            // Just confirmation - verify selection via /api/selection or screenshot
            sendResponse(exchange, 200, successResponse(Map.of("doubleClicked", true)));
        } catch (Exception e) {
            sendResponse(exchange, 400, errorResponse(e.getMessage()));
        }
    }

    // =========================================================================
    // Phase 5: Keyboard Input Endpoints
    // =========================================================================

    private static void handleInputKey(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            ensureDocument();
            JsonNode body = parseBody(exchange);

            String key = body.has("key") ? body.get("key").asText() : "";
            boolean ctrl = body.has("ctrl") && body.get("ctrl").asBoolean();
            boolean shift = body.has("shift") && body.get("shift").asBoolean();
            boolean alt = body.has("alt") && body.get("alt").asBoolean();

            int keyCode = getSwtKeyCode(key);
            char character = key.length() == 1 ? key.charAt(0) : '\0';

            int stateMask = 0;
            if (ctrl) stateMask |= SWT.CTRL;
            if (shift) stateMask |= SWT.SHIFT;
            if (alt) stateMask |= SWT.ALT;

            Event event = createKeyEvent(keyCode, character, stateMask);
            document.handleKeyEvent(event);
            recalcDocument();

            sendResponse(exchange, 200, successResponse(Map.of(
                    "keyPressed", key,
                    "keyCode", keyCode,
                    "modifiers", Map.of("ctrl", ctrl, "shift", shift, "alt", alt)
            )));
        } catch (Exception e) {
            sendResponse(exchange, 400, errorResponse(e.getMessage()));
        }
    }

    private static void handleInputType(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            ensureDocument();
            JsonNode body = parseBody(exchange);

            String text = body.has("text") ? body.get("text").asText() : "";

            typeText(text);

            sendResponse(exchange, 200, successResponse(Map.of(
                    "typed", text,
                    "length", text.length()
            )));
        } catch (Exception e) {
            sendResponse(exchange, 400, errorResponse(e.getMessage()));
        }
    }

    private static Event createKeyEvent(int keyCode, char character, int stateMask) {
        Event event = new Event();
        event.type = SWT.KeyDown;
        event.keyCode = keyCode;
        event.character = character;
        event.stateMask = stateMask;
        event.time = (int) System.currentTimeMillis();
        return event;
    }

    private static int getSwtKeyCode(String key) {
        return switch (key.toUpperCase()) {
            case "UP" -> SWT.ARROW_UP;
            case "DOWN" -> SWT.ARROW_DOWN;
            case "LEFT" -> SWT.ARROW_LEFT;
            case "RIGHT" -> SWT.ARROW_RIGHT;
            case "HOME" -> SWT.HOME;
            case "END" -> SWT.END;
            case "PAGE_UP" -> SWT.PAGE_UP;
            case "PAGE_DOWN" -> SWT.PAGE_DOWN;
            case "BACKSPACE" -> SWT.BS;
            case "DELETE" -> SWT.DEL;
            case "ENTER" -> SWT.CR;
            case "TAB" -> SWT.TAB;
            case "ESCAPE" -> SWT.ESC;
            case "F1" -> SWT.F1;
            case "F2" -> SWT.F2;
            case "F3" -> SWT.F3;
            case "F4" -> SWT.F4;
            case "F5" -> SWT.F5;
            case "F6" -> SWT.F6;
            case "F7" -> SWT.F7;
            case "F8" -> SWT.F8;
            case "F9" -> SWT.F9;
            case "F10" -> SWT.F10;
            case "F11" -> SWT.F11;
            case "F12" -> SWT.F12;
            default -> {
                if (key.length() == 1) {
                    yield key.toLowerCase().charAt(0);
                }
                yield 0;
            }
        };
    }

    private static void typeText(String text) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);

            // Handle surrogate pairs (emoji, etc.)
            if (Character.isHighSurrogate(ch) && i + 1 < text.length()) {
                char low = text.charAt(i + 1);
                if (Character.isLowSurrogate(low)) {
                    sendCharacter(ch);
                    sendCharacter(low);
                    i++;
                    continue;
                }
            }

            sendCharacter(ch);
        }
        recalcDocument();
    }

    private static void sendCharacter(char ch) {
        Event event = new Event();
        event.type = SWT.KeyDown;
        event.character = ch;
        event.keyCode = 0;
        document.handleKeyEvent(event);
    }

    // =========================================================================
    // Query Endpoint - for test setup (get coords before clicking)
    // =========================================================================

    private static void handleQueryCharbox(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "GET")) return;

        try {
            ensureDocument();

            // Parse query params: ?id=p1&char=5
            String query = exchange.getRequestURI().getQuery();
            if (query == null || query.isEmpty()) {
                sendResponse(exchange, 400, errorResponse("Missing query params. Use: ?id=<elementId>&char=<index>"));
                return;
            }

            String id = null;
            int charIndex = -1;

            for (String param : query.split("&")) {
                String[] kv = param.split("=", 2);
                if (kv.length == 2) {
                    if ("id".equals(kv[0])) id = kv[1];
                    else if ("char".equals(kv[0])) charIndex = Integer.parseInt(kv[1]);
                }
            }

            if (id == null) {
                sendResponse(exchange, 400, errorResponse("Missing 'id' param"));
                return;
            }
            if (charIndex < 0) {
                sendResponse(exchange, 400, errorResponse("Missing or invalid 'char' param"));
                return;
            }

            // Find SoftPar by ID
            SoftPar softPar = findSoftParById(id);
            if (softPar == null) {
                sendResponse(exchange, 404, errorResponse("Element not found: " + id));
                return;
            }

            // Get CharBox at index
            TextRun.CharBox charBox = softPar.getCharBoxAt(charIndex);
            if (charBox == null) {
                sendResponse(exchange, 404, errorResponse("CharBox not found at index " + charIndex));
                return;
            }

            sendResponse(exchange, 200, successResponse(Map.of(
                    "id", id,
                    "char", charIndex,
                    "x", charBox.getDocX(),
                    "y", charBox.getDocY()
            )));
        } catch (NumberFormatException e) {
            sendResponse(exchange, 400, errorResponse("Invalid 'char' param: must be integer"));
        } catch (Exception e) {
            sendResponse(exchange, 400, errorResponse(e.getMessage()));
        }
    }

    private static SoftPar findSoftParById(String id) {
        // Traverse document children to find SoftPar with matching ID
        for (TextBlock child : document.getChildren()) {
            if (child instanceof SoftPar sp && id.equals(sp.getId())) {
                return sp;
            }
            // If child is a StructuralBlock, search recursively
            if (child instanceof StructuralBlock sb) {
                SoftPar found = findSoftParInStructuralBlock(sb, id);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static SoftPar findSoftParInStructuralBlock(StructuralBlock block, String id) {
        for (BlockWithOwnHeight child : block.getChildren()) {
            if (child instanceof SoftPar sp && id.equals(sp.getId())) {
                return sp;
            }
            if (child instanceof StructuralBlock sb) {
                SoftPar found = findSoftParInStructuralBlock(sb, id);
                if (found != null) return found;
            }
        }
        return null;
    }

    // =========================================================================
    // Phase 7: Screenshot Endpoint
    // =========================================================================

    private static void handleScreenshot(HttpExchange exchange) throws IOException {
        if (!requireMethod(exchange, "POST")) return;

        try {
            ensureDocument();
            JsonNode body = parseBody(exchange);

            String filename = body.has("filename") ? body.get("filename").asText() : null;
            boolean includeScrollbars = !body.has("includeScrollbars") || body.get("includeScrollbars").asBoolean();
            boolean includeStatusBar = !body.has("includeStatusBar") || body.get("includeStatusBar").asBoolean();

            Path screenshotPath = captureScreenshot(filename, includeScrollbars, includeStatusBar);

            sendResponse(exchange, 200, successResponse(Map.of(
                    "path", screenshotPath.toString(),
                    "width", surface.getPhysicalWidth(),
                    "height", surface.getPhysicalHeight(),
                    "size", Files.size(screenshotPath)
            )));
        } catch (Exception e) {
            log.error("Screenshot failed", e);
            sendResponse(exchange, 500, errorResponse("Screenshot failed: " + e.getMessage()));
        }
    }

    private static Path captureScreenshot(String filename, boolean includeScrollbars, boolean includeStatusBar) throws Exception {
        // Calculate total surface size
        int contentWidth = viewportWidth;
        int contentHeight = viewportHeight;

        if (includeScrollbars) {
            contentWidth += SCROLLBAR_WIDTH;
            contentHeight += SCROLLBAR_WIDTH;
        }
        if (includeStatusBar) {
            contentHeight += STATUSBAR_HEIGHT;
        }

        // Resize surface if needed
        if (surface.getPhysicalWidth() != contentWidth || surface.getPhysicalHeight() != contentHeight) {
            surface.resize(contentWidth, contentHeight);
        }

        // Set scroll position
        surface.setScrollX(scrollX);
        surface.setScrollY(scrollY);

        // Render
        surface.beginPaint();
        surface.fillBackground(GDI32.RGB(255, 255, 255));

        // Render document
        document.render();

        // Draw scrollbars
        if (includeScrollbars) {
            drawVerticalScrollbar(viewportWidth, 0, SCROLLBAR_WIDTH, viewportHeight);
            drawHorizontalScrollbar(0, viewportHeight, viewportWidth, SCROLLBAR_WIDTH);
            // Corner
            surface.fillRect(viewportWidth, viewportHeight, SCROLLBAR_WIDTH, SCROLLBAR_WIDTH, GDI32.RGB(240, 240, 240));
        }

        // Draw status bar
        if (includeStatusBar) {
            int statusY = viewportHeight + (includeScrollbars ? SCROLLBAR_WIDTH : 0);
            drawStatusBar(0, statusY, contentWidth, STATUSBAR_HEIGHT);
        }

        // Capture pixels
        int width = surface.getPhysicalWidth();
        int height = surface.getPhysicalHeight();
        int[] pixels = surface.getPixels().toArray(ValueLayout.JAVA_INT);

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);

        // Generate filename
        if (filename == null || filename.isEmpty()) {
            filename = String.format("screenshot_%03d.png", ++screenshotCounter);
        } else if (!filename.endsWith(".png")) {
            filename += ".png";
        }

        Path outputPath = runOutputDir.resolve(filename);
        ImageIO.write(image, "PNG", outputPath.toFile());
        log.info("Screenshot saved: {} ({} bytes)", outputPath, Files.size(outputPath));

        return outputPath;
    }

    private static void drawVerticalScrollbar(int x, int y, int w, int h) {
        // Track background
        surface.fillRect(x, y, w, h, GDI32.RGB(240, 240, 240));

        // Calculate thumb
        int docHeight = document.getOuterArea().getHeight();
        if (docHeight <= viewportHeight) {
            // No scrolling needed, full thumb
            surface.fillRect(x + 2, y + 2, w - 4, h - 4, GDI32.RGB(200, 200, 200));
            return;
        }

        int thumbHeight = Math.max(20, (int) ((double) viewportHeight / docHeight * h));
        int maxScroll = docHeight - viewportHeight;
        int thumbY = (int) ((double) scrollY / maxScroll * (h - thumbHeight));
        thumbY = Math.max(0, Math.min(thumbY, h - thumbHeight));

        // Draw thumb
        surface.fillRect(x + 2, y + thumbY, w - 4, thumbHeight, GDI32.RGB(180, 180, 180));
    }

    private static void drawHorizontalScrollbar(int x, int y, int w, int h) {
        // Track background
        surface.fillRect(x, y, w, h, GDI32.RGB(240, 240, 240));

        // Calculate thumb
        int docWidth = document.getOuterArea().getWidth();
        if (docWidth <= viewportWidth) {
            // No scrolling needed, full thumb
            surface.fillRect(x + 2, y + 2, w - 4, h - 4, GDI32.RGB(200, 200, 200));
            return;
        }

        int thumbWidth = Math.max(20, (int) ((double) viewportWidth / docWidth * w));
        int maxScroll = docWidth - viewportWidth;
        int thumbX = (int) ((double) scrollX / maxScroll * (w - thumbWidth));
        thumbX = Math.max(0, Math.min(thumbX, w - thumbWidth));

        // Draw thumb
        surface.fillRect(x + thumbX, y + 2, thumbWidth, h - 4, GDI32.RGB(180, 180, 180));
    }

    private static void drawStatusBar(int x, int y, int w, int h) {
        // Background
        surface.fillRect(x, y, w, h, GDI32.RGB(230, 230, 230));

        // Top border
        surface.fillRect(x, y, w, 1, GDI32.RGB(200, 200, 200));

        // Build status text using ONLY PUBLIC METHODS
        StringBuilder sb = new StringBuilder();

        // Dirty indicator
        if (document.isDirty()) {
            sb.append("* Modified");
        } else {
            sb.append("Saved");
        }

        // Caret position - use public getters
        SoftPar focusedSp = document.getFocusedSoftPar();
        if (focusedSp != null) {
            TextRun.CharBox caret = focusedSp.getCaretBox();
            if (caret != null) {
                int col = caret.getIndexInSoftPar() + 1;
                sb.append(" | Col ").append(col);
            }
        }

        // Selection info - use public getSelectedText()
        String selectedText = document.getSelectedText();
        if (!selectedText.isEmpty()) {
            sb.append(" | Sel: ").append(selectedText.length()).append(" chars");
        }

        // Draw text
        surface.drawText(x + 8, y + 5, sb.toString(), GDI32.RGB(60, 60, 60), statusFontRef);
    }

    // =========================================================================
    // Fallback Handler
    // =========================================================================

    private static void handleNotFound(HttpExchange exchange) throws IOException {
        sendResponse(exchange, 404, errorResponse("Endpoint not found: " + exchange.getRequestURI().getPath()));
    }
}
