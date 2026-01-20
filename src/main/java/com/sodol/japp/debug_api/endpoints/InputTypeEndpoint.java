package com.sodol.japp.debug_api.endpoints;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sodol.japp.debug_api.KeyboardHelpers;
import com.sodol.japp.debug_api.MouseHelpers;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Robot;
import java.io.IOException;
import java.lang.invoke.MethodHandles;

/**
 * POST /api/input/type - type text.
 */
public class InputTypeEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;
        Robot r = MouseHelpers.requireRobot(exchange);
        if (r == null) return;

        try {
            JsonNode root = HttpHelpers.parseBody(exchange);
            String text = root.get("text").asText();

            for (char c : text.toCharArray()) {
                KeyboardHelpers.typeChar(r, c);
            }

            log.debug("Typed {} characters", text.length());
            HttpHelpers.sendResponse(exchange, 200,
                    HttpHelpers.successResponse(java.util.Map.of("typed", true, "length", text.length())));
        } catch (Exception e) {
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }
}
