package com.sodol.japp.debug_api.endpoints;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.ControlWalker;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sodol.japp.debug_api.MouseHelpers;
import com.sodol.japp.debug_api.ScreenshotCapture;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Robot;
import java.awt.event.InputEvent;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.atomic.AtomicReference;

/**
 * POST /api/control/click - click control by type/text with animation.
 */
public class ControlClickEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;
        new DebugApiUtils().ensureCursorActivated(app);

        try {
            JsonNode body = HttpHelpers.parseBody(exchange);
            String type = body.has("type") ? body.get("type").asText() : null;
            String text = body.has("text") ? body.get("text").asText() : null;
            Integer index = body.has("index") ? body.get("index").asInt() : null;

            if (type == null && text == null) {
                HttpHelpers.sendResponse(exchange, 400, HttpHelpers.errorResponse("At least 'type' or 'text' required"));
                return;
            }

            AtomicReference<Rectangle> boundsRef = new AtomicReference<>();
            AtomicReference<String> typeRef = new AtomicReference<>();
            AtomicReference<String> textRef = new AtomicReference<>();
            AtomicReference<String> errorRef = new AtomicReference<>();
            AtomicReference<java.util.List<java.util.Map<String, Object>>> matchListRef = new AtomicReference<>();

            app.getDisplay().syncExec(() -> {
                try {
                    Shell activeWindow = DebugApiUtils.getActiveShell(app);

                    // First try to find Controls
                    var controlMatches = new java.util.ArrayList<Control>();
                    ControlWalker.findMatchingControls(activeWindow, type, text, controlMatches);

                    // Also search for Items (CTabItem, TabItem, ToolItem, etc.)
                    var itemMatches = new java.util.ArrayList<ControlWalker.MatchResult>();
                    ControlWalker.findMatchingItems(app, activeWindow, type, text, itemMatches);

                    int totalMatches = controlMatches.size() + itemMatches.size();
                    if (totalMatches == 0) {
                        errorRef.set("No control or item found matching criteria");
                        return;
                    }

                    // Handle index selection
                    if (index != null) {
                        if (index < 0 || index >= totalMatches) {
                            errorRef.set("Index " + index + " out of range (found " + totalMatches + " matches)");
                            return;
                        }
                        if (index < controlMatches.size()) {
                            Control target = controlMatches.get(index);
                            boundsRef.set(MouseHelpers.normalize(app, target.toDisplay(0, 0), target.getBounds()));
                            typeRef.set(target.getClass().getSimpleName());
                            textRef.set(ControlWalker.getControlText(target));
                        } else {
                            ControlWalker.MatchResult mr = itemMatches.get(index - controlMatches.size());
                            boundsRef.set(new Rectangle(mr.x, mr.y, mr.width, mr.height));
                            typeRef.set(mr.type);
                            textRef.set(mr.text);
                        }
                        return;
                    }

                    // Single match - use it
                    if (totalMatches == 1) {
                        if (!controlMatches.isEmpty()) {
                            Control target = controlMatches.get(0);
                            boundsRef.set(MouseHelpers.normalize(app, target.toDisplay(0, 0), target.getBounds()));
                            typeRef.set(target.getClass().getSimpleName());
                            textRef.set(ControlWalker.getControlText(target));
                        } else {
                            ControlWalker.MatchResult mr = itemMatches.get(0);
                            boundsRef.set(new Rectangle(mr.x, mr.y, mr.width, mr.height));
                            typeRef.set(mr.type);
                            textRef.set(mr.text);
                        }
                        return;
                    }

                    // Multiple matches - return list for user to choose
                    var matchList = new java.util.ArrayList<java.util.Map<String, Object>>();
                    int idx = 0;
                    for (Control c : controlMatches) {
                        Rectangle physical = MouseHelpers.normalize(app, c.toDisplay(0, 0), c.getBounds());
                        var info = ControlWalker.buildControlInfo(c.getClass().getSimpleName(), ControlWalker.getControlText(c), physical);
                        info.put("index", idx++);
                        matchList.add(info);
                    }
                    for (ControlWalker.MatchResult mr : itemMatches) {
                        var info = ControlWalker.buildControlInfo(mr.type, mr.text, mr.x, mr.y, mr.width, mr.height);
                        info.put("index", idx++);
                        matchList.add(info);
                    }
                    matchListRef.set(matchList);

                } catch (Exception e) {
                    errorRef.set("Control click failed: " + e.getMessage());
                }
            });

            if (errorRef.get() != null) {
                HttpHelpers.sendResponse(exchange, 400, HttpHelpers.errorResponse(errorRef.get()));
                return;
            }
            if (matchListRef.get() != null) {
                var response = new java.util.LinkedHashMap<String, Object>();
                response.put("error", "Multiple matches found, specify 'index'");
                response.put("matches", matchListRef.get());
                HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(response));
                return;
            }

            Rectangle targetBounds = boundsRef.get();
            int centerX = targetBounds.x + targetBounds.width / 2;
            int centerY = targetBounds.y + targetBounds.height / 2;

            Robot robot = MouseHelpers.getRobot();
            MouseHelpers.animateTo(app, robot, centerX, centerY);
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);

            log.debug("Control click: {} at ({}, {})", typeRef.get(), centerX, centerY);

            AtomicReference<String> screenshotRef = new AtomicReference<>();
            app.getDisplay().syncExec(() -> screenshotRef.set(ScreenshotCapture.captureScreenshotData(app)));

            var response = new java.util.LinkedHashMap<String, Object>();
            response.put("clicked", true);
            response.put("type", typeRef.get());
            response.put("text", textRef.get());
            response.put("x", targetBounds.x);
            response.put("y", targetBounds.y);
            response.put("width", targetBounds.width);
            response.put("height", targetBounds.height);
            response.put("screenshot", screenshotRef.get());
            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(response));

        } catch (Exception e) {
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }
}
