package com.sodol.japp.debug_api.endpoints;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sodol.japp.debug_api.MouseHelpers;
import com.sodol.japp.debug_api.ScreenshotCapture;
import com.sodol.infra.windows.User32;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Robot;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.atomic.AtomicReference;

/**
 * POST /api/input/move - move mouse with visible animation.
 * Always animates over 500ms regardless of distance.
 * Returns full UI state: screenshot, controls, menuItems, window.
 */
public class InputMoveEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;
        Robot r = MouseHelpers.requireRobot(exchange);
        if (r == null) return;

        try {
            JsonNode root = HttpHelpers.parseBody(exchange);
            int physicalTargetX = root.get("x").asInt();
            int physicalTargetY = root.get("y").asInt();

            int[] start = User32.GetPhysicalCursorPos();
            int startX = start != null ? start[0] : 0;
            int startY = start != null ? start[1] : 0;

            MouseHelpers.animateTo(app, r, physicalTargetX, physicalTargetY);

            log.debug("Moved from ({}, {}) to ({}, {})",
                    startX, startY, physicalTargetX, physicalTargetY);

            AtomicReference<java.util.Map<String, Object>> stateRef = new AtomicReference<>();
            app.getDisplay().syncExec(() -> stateRef.set(ScreenshotCapture.captureUIStateWithPaths(app, startX, startY, physicalTargetX, physicalTargetY)));

            var responseData = new java.util.LinkedHashMap<String, Object>();
            responseData.put("moved", true);
            responseData.put("from", java.util.Map.of("x", startX, "y", startY));
            responseData.put("to", java.util.Map.of("x", physicalTargetX, "y", physicalTargetY));
            responseData.put("duration", 500);

            var uiState = stateRef.get();
            if (uiState != null) {
                responseData.putAll(uiState);
            }

            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(responseData));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            HttpHelpers.sendResponse(exchange, 500, HttpHelpers.errorResponse("Move interrupted"));
        } catch (Exception e) {
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }
}
