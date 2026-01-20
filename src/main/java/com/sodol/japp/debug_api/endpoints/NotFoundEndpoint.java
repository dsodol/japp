package com.sodol.japp.debug_api.endpoints;

import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;

/**
 * Fallback handler for unknown endpoints - return 404 with manual.
 */
public class NotFoundEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        HttpHelpers.logRequest(exchange);
        String path = exchange.getRequestURI().getPath();
        log.warn("Unknown endpoint requested: {}", path);

        var result = new java.util.LinkedHashMap<String, Object>();
        result.put("error", "Endpoint not available: " + path);
        result.put("manual", new DebugApiUtils().getManualText(app));
        HttpHelpers.sendResponse(exchange, 404, HttpHelpers.successResponse(result));
    }
}
