package com.sodol.japp.debug_api.endpoints;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.atomic.AtomicReference;

/**
 * GET/POST /api/window/bounds - get or set window position and size.
 * GET: Returns current bounds.
 * POST: Sets bounds (all fields optional - omitted fields keep current value).
 */
public class WindowBoundsEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        HttpHelpers.logRequest(exchange);
        String method = exchange.getRequestMethod();

        Display display = app.getDisplay();
        Shell shell = app.getShell();

        if (method.equals("GET")) {
            AtomicReference<String> result = new AtomicReference<>();
            display.syncExec(() -> {
                Rectangle bounds = shell.getBounds();
                result.set(HttpHelpers.successResponse(java.util.Map.of(
                        "x", bounds.x, "y", bounds.y,
                        "width", bounds.width, "height", bounds.height,
                        "maximized", shell.getMaximized(), "minimized", shell.getMinimized()
                )));
            });
            HttpHelpers.sendResponse(exchange, 200, result.get());

        } else if (method.equals("POST")) {
            try {
                JsonNode root = HttpHelpers.parseBody(exchange);
                AtomicReference<String> result = new AtomicReference<>();

                display.syncExec(() -> {
                    if (shell.getMaximized()) {
                        shell.setMaximized(false);
                    }

                    Rectangle current = shell.getBounds();
                    int x = root.has("x") ? root.get("x").asInt() : current.x;
                    int y = root.has("y") ? root.get("y").asInt() : current.y;
                    int w = root.has("width") ? root.get("width").asInt() : current.width;
                    int h = root.has("height") ? root.get("height").asInt() : current.height;

                    shell.setBounds(x, y, w, h);

                    Rectangle newBounds = shell.getBounds();
                    log.debug("Window bounds set to ({}, {}, {}, {})",
                            newBounds.x, newBounds.y, newBounds.width, newBounds.height);
                    result.set(HttpHelpers.successResponse(java.util.Map.of(
                            "x", newBounds.x, "y", newBounds.y,
                            "width", newBounds.width, "height", newBounds.height,
                            "maximized", shell.getMaximized()
                    )));
                });

                HttpHelpers.sendResponse(exchange, 200, result.get());
            } catch (Exception e) {
                HttpHelpers.sendBadRequest(exchange, e);
            }

        } else {
            HttpHelpers.sendResponse(exchange, 405, HttpHelpers.errorResponse("Method not allowed"));
        }
    }
}
