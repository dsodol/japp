package com.sodol.japp.debug_api.endpoints;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.DebugCursor;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * GET /api/cursor/info - get control path at cursor without moving/clicking.
 * Also includes debug cursor status.
 */
public class CursorInfoEndpoint {

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "GET")) return;

        AtomicReference<String> result = new AtomicReference<>();
        app.getDisplay().syncExec(() -> {
            var info = new DebugApiUtils().getControlAtCursorWithPath(app);
            if (info == null) {
                result.set(HttpHelpers.errorResponse("Shell not available"));
            } else {
                // Add debug cursor status
                DebugCursor debugCursor = app.getDebugCursor();
                Map<String, Object> debugCursorStatus = new LinkedHashMap<>();
                debugCursorStatus.put("exists", debugCursor != null);
                if (debugCursor != null) {
                    debugCursorStatus.put("active", debugCursor.isActive());
                }
                var debugCursorImage = app.getDebugCursorImage();
                debugCursorStatus.put("imageExists", debugCursorImage != null);
                if (debugCursorImage != null) {
                    debugCursorStatus.put("imageCreated", debugCursorImage.isCreated());
                }
                info.put("debugCursor", debugCursorStatus);

                result.set(HttpHelpers.successResponse(info));
            }
        });
        HttpHelpers.sendResponse(exchange, 200, result.get());
    }
}
