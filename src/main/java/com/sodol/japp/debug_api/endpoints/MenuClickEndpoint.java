package com.sodol.japp.debug_api.endpoints;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sodol.japp.debug_api.MenuWalker;
import com.sodol.japp.debug_api.MouseHelpers;
import com.sodol.japp.debug_api.ScreenshotCapture;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Robot;
import java.awt.event.InputEvent;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.concurrent.atomic.AtomicReference;

/**
 * POST /api/menu/click - click menu item by path with animated L-shape navigation.
 * Path format: "File/New/Kleopatra" or "File/Exit"
 */
public class MenuClickEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;
        new DebugApiUtils().ensureCursorActivated(app);

        try {
            JsonNode body = HttpHelpers.parseBody(exchange);
            String path = body.has("path") ? body.get("path").asText() : null;

            if (path == null || path.isEmpty()) {
                HttpHelpers.sendResponse(exchange, 400, HttpHelpers.errorResponse("'path' required (e.g., 'File/New/Kleopatra')"));
                return;
            }

            String[] segments = path.split("/");
            if (segments.length == 0) {
                HttpHelpers.sendResponse(exchange, 400, HttpHelpers.errorResponse("Invalid path"));
                return;
            }

            try {
                var response = navigateMenuPath(app, segments);
                HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(response));
            } catch (Exception e) {
                HttpHelpers.sendResponse(exchange, 400, HttpHelpers.errorResponse("Menu navigation failed: " + e.getMessage()));
            }

        } catch (Exception e) {
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }

    /**
     * Navigate menu path with animated L-shape movement.
     */
    private static java.util.Map<String, Object> navigateMenuPath(App app, String[] segments) throws Exception {
        Display display = app.getDisplay();
        Robot robot = MouseHelpers.getRobot();
        var clickedItems = new java.util.ArrayList<java.util.Map<String, Object>>();

        for (int i = 0; i < segments.length; i++) {
            final String segment = segments[i].trim();
            final int segmentIndex = i;

            AtomicReference<Rectangle> boundsRef = new AtomicReference<>();
            AtomicReference<Boolean> hasSubmenuRef = new AtomicReference<>();
            AtomicReference<String> errorRef = new AtomicReference<>();

            display.syncExec(() -> {
                try {
                    Menu menuBar = app.getShell().getMenuBar();
                    if (menuBar == null) {
                        errorRef.set("No menu bar found");
                        return;
                    }

                    MenuItem item = null;
                    if (segmentIndex == 0) {
                        for (MenuItem mi : menuBar.getItems()) {
                            if (segment.equalsIgnoreCase(mi.getText().replace("&", ""))) {
                                item = mi;
                                break;
                            }
                        }
                    } else {
                        item = MenuWalker.findVisibleMenuItem(app, segment);
                    }

                    if (item == null) {
                        errorRef.set("Menu item not found: " + segment);
                        return;
                    }

                    boundsRef.set(MenuWalker.getMenuItemBounds(app, item));
                    hasSubmenuRef.set((item.getStyle() & SWT.CASCADE) != 0);
                } catch (Exception e) {
                    errorRef.set(e.getMessage());
                }
            });

            if (errorRef.get() != null) {
                throw new Exception(errorRef.get());
            }

            Rectangle itemBounds = boundsRef.get();
            boolean isLastItem = (i == segments.length - 1);

            int centerX = itemBounds.x + itemBounds.width / 2;
            int centerY = itemBounds.y + itemBounds.height / 2;

            if (segmentIndex == 0) {
                MouseHelpers.animateTo(app, robot, centerX, centerY);
            } else {
                MouseHelpers.animateLShape(app, robot, centerX, centerY);
            }

            var itemInfo = new java.util.LinkedHashMap<String, Object>();
            itemInfo.put("text", segment);
            itemInfo.put("x", itemBounds.x);
            itemInfo.put("y", itemBounds.y);
            itemInfo.put("width", itemBounds.width);
            itemInfo.put("height", itemBounds.height);
            clickedItems.add(itemInfo);

            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
            log.debug("Menu click: {} at ({}, {})", segment, centerX, centerY);

            if (!isLastItem) {
                Thread.sleep(150);
                display.syncExec(() -> {
                    while (display.readAndDispatch()) {}
                });
            }
        }

        AtomicReference<String> screenshotRef = new AtomicReference<>();
        display.syncExec(() -> {
            screenshotRef.set(ScreenshotCapture.captureScreenshotData(app));
        });

        var response = new java.util.LinkedHashMap<String, Object>();
        response.put("clicked", clickedItems);
        response.put("screenshot", screenshotRef.get());
        return response;
    }
}
