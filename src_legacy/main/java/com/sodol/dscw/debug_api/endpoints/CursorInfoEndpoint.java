package com.sodol.dscw.debug_api.endpoints;

import com.sodol.dscw.App;
import com.sodol.dscw.debug_api.DebugApiUtils;
import com.sodol.dscw.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * GET /api/cursor/info - get control path at cursor without moving/clicking.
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
                result.set(HttpHelpers.successResponse(info));
            }
        });
        HttpHelpers.sendResponse(exchange, 200, result.get());
    }
}
