package com.sodol.japp.debug_api.endpoints;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.util.Map;

/**
 * POST /api/cursor/hide - hide the debug cursor overlay and restore the system cursor.
 */
public class CursorHideEndpoint {

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;
        boolean active = DebugApiUtils.setCursorActive(app, false);
        HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(Map.of("active", active)));
    }
}
