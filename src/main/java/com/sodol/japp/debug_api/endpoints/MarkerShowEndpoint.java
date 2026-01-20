package com.sodol.japp.debug_api.endpoints;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.atomic.AtomicReference;

/**
 * POST /api/marker/show - display a cross marker at screen coordinates.
 * Used for cursor positioning calibration.
 * Request body: {"x": int, "y": int, "size": int (optional, default 50)}
 */
public class MarkerShowEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;

        try {
            JsonNode root = HttpHelpers.parseBody(exchange);
            int x = root.get("x").asInt();
            int y = root.get("y").asInt();
            int size = root.has("size") ? root.get("size").asInt() : 50;

            Display display = app.getDisplay();
            AtomicReference<String> result = new AtomicReference<>();
            display.syncExec(() -> {
                Shell markerShell = DebugApiUtils.getMarkerShell();
                if (markerShell != null && !markerShell.isDisposed()) {
                    markerShell.dispose();
                }

                Shell newMarkerShell = new Shell(display, SWT.NO_TRIM | SWT.ON_TOP);
                newMarkerShell.setSize(size, size);
                newMarkerShell.setLocation(x - size / 2, y - size / 2);

                final int markerSize = size;
                newMarkerShell.addPaintListener(e -> {
                    e.gc.setForeground(display.getSystemColor(SWT.COLOR_RED));
                    e.gc.setLineWidth(3);
                    int mid = markerSize / 2;
                    e.gc.drawLine(0, mid, markerSize, mid);
                    e.gc.drawLine(mid, 0, mid, markerSize);
                });

                newMarkerShell.open();
                DebugApiUtils.setMarkerShell(newMarkerShell);
                log.info("Marker shown at ({}, {}) with size {}", x, y, size);
                result.set(HttpHelpers.successResponse(java.util.Map.of("shown", true, "x", x, "y", y, "size", size)));
            });

            HttpHelpers.sendResponse(exchange, 200, result.get());
        } catch (Exception e) {
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }
}
