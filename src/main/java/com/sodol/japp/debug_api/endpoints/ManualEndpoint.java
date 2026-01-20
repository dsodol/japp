package com.sodol.japp.debug_api.endpoints;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;

/**
 * GET /api/manual - returns user manual for UI automation.
 * GET /api/endpoints - also handled by this endpoint (same content).
 */
public class ManualEndpoint {

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "GET")) return;

        var result = new java.util.LinkedHashMap<String, Object>();
        result.put("manual", new DebugApiUtils().getManualText(app));
        HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(result));
    }
}
