package com.sodol.japp.debug_api.endpoints;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sodol.japp.debug_api.MouseHelpers;
import com.sodol.japp.debug_api.ScreenshotCapture;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Robot;
import java.awt.event.InputEvent;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.atomic.AtomicReference;

/**
 * POST /api/input/drag - drag from one position to another.
 * Parameters: fromX, fromY, toX, toY
 * Action: move to start, mousePress, animate to end, mouseRelease
 */
public class InputDragEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;
        Robot r = MouseHelpers.requireRobot(exchange);
        if (r == null) return;

        try {
            JsonNode root = HttpHelpers.parseBody(exchange);
            int physicalFromX = root.get("fromX").asInt();
            int physicalFromY = root.get("fromY").asInt();
            int physicalToX = root.get("toX").asInt();
            int physicalToY = root.get("toY").asInt();

            int[] fromLogical = MouseHelpers.toLogical(app, physicalFromX, physicalFromY);
            int[] toLogical = MouseHelpers.toLogical(app, physicalToX, physicalToY);

            // Move to start position
            r.mouseMove(fromLogical[0], fromLogical[1]);
            Thread.sleep(100);

            // Press, drag, release
            r.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            Thread.sleep(50);

            // Animate drag over 500ms
            int steps = 50;
            for (int i = 1; i <= steps; i++) {
                double t = (double) i / steps;
                int x = (int) (fromLogical[0] + t * (toLogical[0] - fromLogical[0]));
                int y = (int) (fromLogical[1] + t * (toLogical[1] - fromLogical[1]));
                r.mouseMove(x, y);
                Thread.sleep(10);
            }

            r.mouseMove(toLogical[0], toLogical[1]);
            Thread.sleep(50);
            r.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);

            log.debug("Dragged from ({}, {}) to ({}, {})",
                    physicalFromX, physicalFromY, physicalToX, physicalToY);

            AtomicReference<java.util.Map<String, Object>> stateRef = new AtomicReference<>();
            app.getDisplay().syncExec(() -> stateRef.set(ScreenshotCapture.captureUIStateWithPaths(app, physicalFromX, physicalFromY, physicalToX, physicalToY)));

            var responseData = new java.util.LinkedHashMap<String, Object>();
            responseData.put("dragged", true);
            responseData.put("from", java.util.Map.of("x", physicalFromX, "y", physicalFromY));
            responseData.put("to", java.util.Map.of("x", physicalToX, "y", physicalToY));

            var uiState = stateRef.get();
            if (uiState != null) {
                responseData.putAll(uiState);
            }

            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(responseData));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            HttpHelpers.sendResponse(exchange, 500, HttpHelpers.errorResponse("Drag interrupted"));
        } catch (Exception e) {
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }
}
