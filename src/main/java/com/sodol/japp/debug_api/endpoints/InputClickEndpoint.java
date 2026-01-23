package com.sodol.japp.debug_api.endpoints;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sodol.japp.debug_api.MouseHelpers;
import com.sodol.japp.debug_api.ScreenshotCapture;
import com.sodol.infra.windows.User32;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Robot;
import java.awt.event.InputEvent;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.atomic.AtomicReference;

/**
 * POST /api/input/click - click at coordinates or current position.
 * Optional x, y: If provided, animates mouse to position (500ms) then clicks.
 *                If omitted, clicks at current mouse position.
 * Optional "button" parameter: "left" (default), "right", "middle"
 * Returns full UI state: screenshot, controls, menuItems, window.
 */
public class InputClickEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;
        new DebugApiUtils().ensureCursorActivated(app);
        Robot r = MouseHelpers.requireRobot(exchange);
        if (r == null) return;

        try {
            JsonNode root = HttpHelpers.parseBody(exchange);
            String button = root.has("button") ? root.get("button").asText() : "left";
            boolean hasCoordinates = root.has("x") && root.has("y");

            int buttonMask = switch (button) {
                case "right" -> InputEvent.BUTTON3_DOWN_MASK;
                case "middle" -> InputEvent.BUTTON2_DOWN_MASK;
                default -> InputEvent.BUTTON1_DOWN_MASK;
            };

            // Capture starting position BEFORE any movement (physical coords)
            int[] startPos = User32.GetPhysicalCursorPos();
            int startX = startPos != null ? startPos[0] : 0;
            int startY = startPos != null ? startPos[1] : 0;

            // If coordinates provided, animate mouse to target first
            if (hasCoordinates) {
                int physicalTargetX = root.get("x").asInt();
                int physicalTargetY = root.get("y").asInt();
                MouseHelpers.animateTo(app, r, physicalTargetX, physicalTargetY);
                log.debug("Moved from ({}, {}) to ({}, {}) before click",
                        startX, startY, physicalTargetX, physicalTargetY);
            }

            // Get position just before clicking (physical coords)
            int[] clickPos = User32.GetPhysicalCursorPos();
            int clickX = clickPos != null ? clickPos[0] : 0;
            int clickY = clickPos != null ? clickPos[1] : 0;

            // Click
            r.mousePress(buttonMask);
            r.mouseRelease(buttonMask);
            Thread.sleep(50);  // Let UI update

            log.debug("Clicked {} at ({}, {})", button, clickX, clickY);

            // Capture UI state with from/to paths (all physical coords)
            AtomicReference<java.util.Map<String, Object>> stateRef = new AtomicReference<>();
            app.getDisplay().syncExec(() -> stateRef.set(ScreenshotCapture.captureUIStateWithPaths(app, startX, startY, clickX, clickY)));

            var responseData = new java.util.LinkedHashMap<String, Object>();
            responseData.put("clicked", true);
            responseData.put("button", button);
            responseData.put("position", java.util.Map.of("x", clickX, "y", clickY));

            var uiState = stateRef.get();
            if (uiState != null) {
                responseData.putAll(uiState);
            }

            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(responseData));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            HttpHelpers.sendResponse(exchange, 500, HttpHelpers.errorResponse("Click interrupted"));
        } catch (Exception e) {
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }
}
