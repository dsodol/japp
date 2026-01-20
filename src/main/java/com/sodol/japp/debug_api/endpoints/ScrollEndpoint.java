package com.sodol.japp.debug_api.endpoints;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.debug_api.ControlWalker;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.HttpHelpers;
import com.sodol.japp.debug_api.MouseHelpers;
import com.sodol.japp.debug_api.ScreenshotCapture;
import com.sun.net.httpserver.HttpExchange;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * POST /api/scroll - scroll a control programmatically.
 *
 * Parameters:
 *   x, y: Find scrollable control at these coordinates (physical pixels)
 *   OR
 *   type: Find first scrollable control by class name (e.g., "FarTerminalCanvas")
 *
 *   direction: "up", "down", "top", "bottom" (required)
 *   amount: Lines to scroll (default 3, ignored for top/bottom)
 *
 * Returns scrolled control info and screenshot.
 */
public class ScrollEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void handle(App app, HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;

        try {
            JsonNode root = HttpHelpers.parseBody(exchange);

            String direction = root.has("direction") ? root.get("direction").asText() : null;
            if (direction == null || (!direction.equals("up") && !direction.equals("down")
                    && !direction.equals("top") && !direction.equals("bottom"))) {
                HttpHelpers.sendResponse(exchange, 400,
                    HttpHelpers.errorResponse("'direction' required: 'up', 'down', 'top', or 'bottom'"));
                return;
            }

            int amount = root.has("amount") ? root.get("amount").asInt() : 3;
            boolean hasCoords = root.has("x") && root.has("y");
            String type = root.has("type") ? root.get("type").asText() : null;

            if (!hasCoords && type == null) {
                HttpHelpers.sendResponse(exchange, 400,
                    HttpHelpers.errorResponse("Either 'x'/'y' coordinates or 'type' required"));
                return;
            }

            AtomicReference<String> errorRef = new AtomicReference<>();
            AtomicReference<String> controlTypeRef = new AtomicReference<>();
            AtomicReference<String> screenshotRef = new AtomicReference<>();
            AtomicReference<Integer> scrolledAmountRef = new AtomicReference<>(0);

            final int physX = hasCoords ? root.get("x").asInt() : 0;
            final int physY = hasCoords ? root.get("y").asInt() : 0;
            final String targetType = type;
            final String dir = direction;
            final int scrollAmount = amount;

            app.getDisplay().syncExec(() -> {
                try {
                    Shell shell = DebugApiUtils.getActiveShell(app);
                    Scrollable target = null;

                    if (hasCoords) {
                        // Find by coordinates
                        int[] logical = MouseHelpers.toLogical(app, physX, physY);
                        Point pt = shell.getDisplay().map(null, shell, logical[0], logical[1]);
                        Control control = findControlAt(shell, pt.x, pt.y);
                        if (control instanceof Scrollable s && s.getVerticalBar() != null) {
                            target = s;
                        } else {
                            // Try parent
                            while (control != null) {
                                if (control instanceof Scrollable s && s.getVerticalBar() != null) {
                                    target = s;
                                    break;
                                }
                                control = control.getParent();
                            }
                        }
                    } else {
                        // Find by type
                        var matches = new ArrayList<Control>();
                        ControlWalker.findMatchingControls(shell, targetType, null, matches);
                        for (Control c : matches) {
                            if (c instanceof Scrollable s && s.getVerticalBar() != null) {
                                target = s;
                                break;
                            }
                        }
                    }

                    if (target == null) {
                        errorRef.set("No scrollable control found");
                        return;
                    }

                    controlTypeRef.set(target.getClass().getSimpleName());
                    ScrollBar vBar = target.getVerticalBar();
                    int oldSelection = vBar.getSelection();
                    int newSelection = oldSelection;
                    int increment = vBar.getIncrement();
                    if (increment == 0) increment = 1;

                    switch (dir) {
                        case "up" -> newSelection = Math.max(vBar.getMinimum(),
                            oldSelection - scrollAmount * increment);
                        case "down" -> newSelection = Math.min(vBar.getMaximum() - vBar.getThumb(),
                            oldSelection + scrollAmount * increment);
                        case "top" -> newSelection = vBar.getMinimum();
                        case "bottom" -> newSelection = vBar.getMaximum() - vBar.getThumb();
                    }

                    vBar.setSelection(newSelection);
                    scrolledAmountRef.set(Math.abs(newSelection - oldSelection) / Math.max(1, increment));

                    // Fire selection event to notify control
                    Event event = new Event();
                    event.widget = vBar;
                    vBar.notifyListeners(SWT.Selection, event);

                    // Redraw the control
                    target.redraw();

                    log.debug("Scrolled {} {} by {} (selection: {} -> {})",
                        controlTypeRef.get(), dir, scrolledAmountRef.get(), oldSelection, newSelection);

                    // Capture screenshot
                    screenshotRef.set(ScreenshotCapture.captureScreenshotData(app));

                } catch (Exception e) {
                    errorRef.set("Scroll failed: " + e.getMessage());
                    log.error("Scroll error", e);
                }
            });

            if (errorRef.get() != null) {
                HttpHelpers.sendResponse(exchange, 400, HttpHelpers.errorResponse(errorRef.get()));
                return;
            }

            var response = new java.util.LinkedHashMap<String, Object>();
            response.put("scrolled", true);
            response.put("control", controlTypeRef.get());
            response.put("direction", direction);
            response.put("amount", scrolledAmountRef.get());
            response.put("screenshot", screenshotRef.get());

            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(response));

        } catch (Exception e) {
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }

    private static Control findControlAt(Composite parent, int x, int y) {
        Control[] children = parent.getChildren();
        // Iterate in reverse order (topmost first)
        for (int i = children.length - 1; i >= 0; i--) {
            Control child = children[i];
            if (!child.isVisible()) continue;

            var bounds = child.getBounds();
            if (bounds.contains(x, y)) {
                if (child instanceof Composite composite) {
                    Point childPoint = new Point(x - bounds.x, y - bounds.y);
                    Control deepest = findControlAt(composite, childPoint.x, childPoint.y);
                    if (deepest != null) return deepest;
                }
                return child;
            }
        }
        return null;
    }
}
