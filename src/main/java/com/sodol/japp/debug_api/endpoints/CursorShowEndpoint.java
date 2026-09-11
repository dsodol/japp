package com.sodol.japp.debug_api.endpoints;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.util.Map;

/**
 * POST /api/cursor/show - show the debug cursor overlay that follows the mouse.
 * The overlay is off by default; this is the only way to switch it on through the API.
 */
public class CursorShowEndpoint {

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;
        boolean active = DebugApiUtils.setCursorActive(app, true);
        HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(Map.of("active", active)));
    }
}
