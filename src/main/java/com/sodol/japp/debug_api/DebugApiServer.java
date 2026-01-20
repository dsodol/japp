package com.sodol.japp.debug_api;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.endpoints.*;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Debug API server - HTTP server for runtime inspection and UI automation.
 *
 * This class handles server lifecycle (start/stop) only.
 * All endpoint handlers are in separate classes under the endpoints/ package.
 * Shared utilities are in DebugApiUtils.
 */
public class DebugApiServer {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static HttpServer server;
    private static java.util.concurrent.ExecutorService executor;

    protected final App app;
    protected final DebugSettings debugSettings;

    public App getApp() {
        return app;
    }

    public DebugApiServer(App app) {
        this.app = app;
        this.debugSettings = new DebugSettings();  // Phase 1: hardcoded defaults
    }

    /**
     * Set supplier for DebuggableFrame (e.g., ClaudeFrame).
     */
    public static void setDebuggableFrameSupplier(Supplier<DebuggableFrame> supplier) {
        DebugApiUtils.setDebuggableFrameSupplier(supplier);
    }

    /**
     * Start the debug API server.
     * UI references are obtained from this.getApp().
     */
    public void start() {
        Path workingDirectory = this.getApp().getWorkingDirectory();

        // Try up to 100 ports starting from configured port
        final int MAX_ATTEMPTS = 100;
        int port = debugSettings.getPort();
        int actualPort;

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            actualPort = port + attempt;
            try {
                server = HttpServer.create(new InetSocketAddress("localhost", actualPort), 0);

                AtomicInteger counter = new AtomicInteger(1);
                executor = Executors.newFixedThreadPool(2, r -> {
                    Thread t = new Thread(r, "DebugApi-" + counter.getAndIncrement());
                    t.setDaemon(true);
                    return t;
                });
                server.setExecutor(executor);

                // Register all endpoint handlers - all use lambda pattern to pass app
                server.createContext("/api/status", exchange -> StatusEndpoint.handle(app, exchange));
                server.createContext("/api/close", exchange -> CloseEndpoint.handle(app, exchange));
                server.createContext("/api/screenshot", exchange -> ScreenshotEndpoint.handle(app, exchange));
                server.createContext("/api/window/bounds", exchange -> WindowBoundsEndpoint.handle(app, exchange));
                server.createContext("/api/window/activate", exchange -> WindowActivateEndpoint.handle(app, exchange));
                server.createContext("/api/input/click", exchange -> InputClickEndpoint.handle(app, exchange));
                server.createContext("/api/input/doubleclick", exchange -> InputDoubleClickEndpoint.handle(app, exchange));
                server.createContext("/api/input/move", exchange -> InputMoveEndpoint.handle(app, exchange));
                server.createContext("/api/input/drag", exchange -> InputDragEndpoint.handle(app, exchange));
                server.createContext("/api/input/type", exchange -> InputTypeEndpoint.handle(app, exchange));
                server.createContext("/api/input/key", exchange -> InputKeyEndpoint.handle(app, exchange));
                server.createContext("/api/marker/show", exchange -> MarkerShowEndpoint.handle(app, exchange));
                server.createContext("/api/marker/hide", exchange -> MarkerHideEndpoint.handle(app, exchange));
                server.createContext("/api/manual", exchange -> ManualEndpoint.handle(app, exchange));
                server.createContext("/api/browser/script", exchange -> BrowserScriptEndpoint.handle(app, exchange));
                server.createContext("/api/cursor/info", exchange -> CursorInfoEndpoint.handle(app, exchange));
                server.createContext("/api/menu/click", exchange -> MenuClickEndpoint.handle(app, exchange));
                server.createContext("/api/control/click", exchange -> ControlClickEndpoint.handle(app, exchange));
                server.createContext("/api/scroll", exchange -> ScrollEndpoint.handle(app, exchange));
                server.createContext("/api/endpoints", exchange -> ManualEndpoint.handle(app, exchange));
                server.createContext("/", exchange -> NotFoundEndpoint.handle(app, exchange));

                // Create screenshots directory
                Path screenshotsDir = workingDirectory.resolve("data_runtime").resolve("screenshots");
                try {
                    Files.createDirectories(screenshotsDir);
                } catch (IOException e) {
                    log.warn("Failed to create screenshots dir: {}", e.getMessage());
                }
                ScreenshotCapture.setScreenshotsDir(screenshotsDir);

                server.start();
                log.info("Debug API started on port {}", actualPort);

                // Activate debug cursor when Debug API starts
                DebugCursor cursor = app.getDebugCursor();
                if (cursor != null) {
                    app.getDisplay().asyncExec(() -> {
                        cursor.activate(app.getDisplay());
                    });
                }

                return;  // Success

            } catch (java.net.BindException e) {
                log.debug("Port {} in use, trying next", actualPort);
                // Continue to next port
            } catch (IOException e) {
                log.error("Failed to start debug API server: {}", e.getMessage());
                throw new RuntimeException("Failed to start debug API server: " + e.getMessage(), e);
            }
        }

        // All ports exhausted
        log.error("Debug API: all ports {}-{} in use", port, port + MAX_ATTEMPTS - 1);
        throw new RuntimeException("Debug API: no available port in range " + port + "-" + (port + MAX_ATTEMPTS - 1));
    }

    /**
     * Stop the server.
     */
    public static void stop() {
        if (server != null) {
            server.stop(0);
            log.info("Debug API server stopped");
        }
        if (executor != null) {
            executor.shutdownNow();
        }
        cleanupScreenshots();
    }

    /**
     * Delete all screenshots on exit.
     */
    private static void cleanupScreenshots() {
        Path screenshotsDir = ScreenshotCapture.getScreenshotsDir();
        if (screenshotsDir == null || !Files.exists(screenshotsDir)) {
            return;
        }
        try {
            Files.list(screenshotsDir)
                    .filter(p -> p.toString().endsWith(".png"))
                    .forEach(p -> {
                        try {
                            Files.delete(p);
                        } catch (IOException e) {
                            // ignore
                        }
                    });
            log.debug("Cleaned up screenshots directory");
        } catch (IOException e) {
            log.warn("Failed to cleanup screenshots: {}", e.getMessage());
        }
    }
}
