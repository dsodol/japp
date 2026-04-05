package com.sodol.japp.debug_api.endpoints;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sodol.japp.debug_api.ScreenshotCapture;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * GET /api/screenshot - capture window screenshot.
 * GET /api/screenshot?fullscreen=true - capture full screen.
 * Returns single image with cursor overlay, mouse coordinates, and window bounds.
 */
public class ScreenshotEndpoint {
    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "GET")) return;

        // Check for fullscreen parameter
        String query = exchange.getRequestURI().getQuery();
        boolean fullscreen = query != null && query.contains("fullscreen=true");

        Display display = app.getDisplay();
        Shell shell = app.getShell();
        AtomicReference<String> result = new AtomicReference<>();
        display.syncExec(() -> {
            String screenshotPath = ScreenshotCapture.captureScreenshotData(app, fullscreen);
            if (screenshotPath == null) {
                result.set(HttpHelpers.errorResponse("Screenshot failed"));
                return;
            }

            Point cursorPos = display.getCursorLocation();
            Rectangle bounds = shell.getBounds();

            java.util.List<java.util.Map<String, Object>> children = new java.util.ArrayList<>();
            for (Shell child : shell.getShells()) {
                if (!child.isDisposed() && child.isVisible()) {
                    Rectangle childBounds = child.getBounds();
                    children.add(java.util.Map.of(
                            "title", child.getText(),
                            "x", childBounds.x, "y", childBounds.y,
                            "width", childBounds.width, "height", childBounds.height
                    ));
                }
            }

            var responseData = new java.util.LinkedHashMap<String, Object>();
            responseData.put("image", screenshotPath);
            responseData.put("mouse", java.util.Map.of("x", cursorPos.x, "y", cursorPos.y));
            responseData.put("window", java.util.Map.of(
                    "main", java.util.Map.of("x", bounds.x, "y", bounds.y, "width", bounds.width, "height", bounds.height),
                    "children", children
            ));
            result.set(HttpHelpers.successResponse(responseData));
        });

        HttpHelpers.sendResponse(exchange, 200, result.get());
    }
}
