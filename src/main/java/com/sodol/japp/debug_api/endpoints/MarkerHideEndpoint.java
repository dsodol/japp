package com.sodol.japp.debug_api.endpoints;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.atomic.AtomicReference;

/**
 * POST /api/marker/hide - remove the marker overlay.
 */
public class MarkerHideEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;

        AtomicReference<String> result = new AtomicReference<>();
        app.getDisplay().syncExec(() -> {
            Shell markerShell = DebugApiUtils.getMarkerShell();
            boolean wasVisible = markerShell != null && !markerShell.isDisposed();
            if (wasVisible) {
                markerShell.dispose();
                DebugApiUtils.setMarkerShell(null);
            }

            log.info("Marker hidden (was visible: {})", wasVisible);
            result.set(HttpHelpers.successResponse(java.util.Map.of(
                    "hidden", true,
                    "wasVisible", wasVisible
            )));
        });

        HttpHelpers.sendResponse(exchange, 200, result.get());
    }
}
