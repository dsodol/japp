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
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.lang.invoke.MethodHandles;

/**
 * POST /api/input/key - press key with modifiers.
 */
public class InputKeyEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;
        Robot r = MouseHelpers.requireRobot(exchange);
        if (r == null) return;

        try {
            JsonNode root = HttpHelpers.parseBody(exchange);
            String key = root.get("key").asText().toUpperCase();
            boolean ctrl = root.has("ctrl") && root.get("ctrl").asBoolean();
            boolean alt = root.has("alt") && root.get("alt").asBoolean();
            boolean shift = root.has("shift") && root.get("shift").asBoolean();

            int keyCode = KeyboardHelpers.getKeyCode(key);
            if (keyCode == KeyEvent.VK_UNDEFINED) {
                HttpHelpers.sendResponse(exchange, 400, HttpHelpers.errorResponse("Unknown key: " + key));
                return;
            }

            if (ctrl) r.keyPress(KeyEvent.VK_CONTROL);
            if (alt) r.keyPress(KeyEvent.VK_ALT);
            if (shift) r.keyPress(KeyEvent.VK_SHIFT);

            r.keyPress(keyCode);
            r.keyRelease(keyCode);

            if (shift) r.keyRelease(KeyEvent.VK_SHIFT);
            if (alt) r.keyRelease(KeyEvent.VK_ALT);
            if (ctrl) r.keyRelease(KeyEvent.VK_CONTROL);

            log.debug("Pressed key {} (ctrl={}, alt={}, shift={})", key, ctrl, alt, shift);
            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(java.util.Map.of(
                    "pressed", true, "key", key, "ctrl", ctrl, "alt", alt, "shift", shift
            )));
        } catch (Exception e) {
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }
}
