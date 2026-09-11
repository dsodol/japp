package com.sodol.japp.debug_api;

import com.sodol.japp.core.App;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * Core utilities for Debug API.
 * Contains shared state, window helpers, and path finding.
 *
 * Related helpers:
 * - HttpHelpers: Request/response handling
 * - MouseHelpers: Cursor and DPI conversion
 * - KeyboardHelpers: Key codes and typing
 * - ControlWalker: Control enumeration
 * - MenuWalker: Menu enumeration
 * - ScreenshotCapture: Screenshots and UI state
 */
public class DebugApiUtils {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Shared state
    private static Shell markerShell;
    // Written on the SWT UI thread (frame focus), read on the HTTP worker thread; volatile for visibility.
    private static volatile Supplier<DebuggableFrame> debuggableFrameSupplier;



    // ========== Shared State Accessors ==========

    public static Shell getMarkerShell() {
        return markerShell;
    }

    public static void setMarkerShell(Shell shell) {
        markerShell = shell;
    }

    public static void setDebuggableFrameSupplier(Supplier<DebuggableFrame> supplier) {
        debuggableFrameSupplier = supplier;
    }

    public static Supplier<DebuggableFrame> getDebuggableFrameSupplier() {
        return debuggableFrameSupplier;
    }

    // ========== Cursor Activation ==========

    /**
     * Show or hide the debug cursor overlay. It is off by default and nothing activates it
     * implicitly: the overlay follows the mouse across the whole screen, which is unwanted while
     * an app is being driven in the background. POST /api/cursor/show and /api/cursor/hide call this.
     *
     * @return whether the overlay is active afterwards
     */
    public static boolean setCursorActive(App app, boolean active) {
        DebugCursor cursor = app.getDebugCursor();
        Display display = app.getDisplay();
        if (cursor == null || display == null || display.isDisposed()) {
            return false;
        }
        java.util.concurrent.atomic.AtomicBoolean result = new java.util.concurrent.atomic.AtomicBoolean();
        display.syncExec(() -> {
            if (active) {
                cursor.activate(display);
            } else {
                cursor.deactivate();
            }
            result.set(cursor.isActive());
        });
        log.info("Debug cursor {} through the API", result.get() ? "shown" : "hidden");
        return result.get();
    }

    // ========== Window Helpers ==========

    /**
     * Get active window: topmost visible dialog, or main shell.
     */
    public static Shell getActiveShell(App app) {
        Shell shell = app.getShell();
        for (Shell child : shell.getShells()) {
            if (!child.isDisposed() && child.isVisible()) {
                return child;
            }
        }
        return shell;
    }

    /**
     * Convert Rectangle bounds to a simple Map for JSON serialization.
     */
    public static java.util.Map<String, Object> boundsToMap(Rectangle bounds) {
        return java.util.Map.of("x", bounds.x, "y", bounds.y, "width", bounds.width, "height", bounds.height);
    }

    // ========== Control Info at Cursor ==========

    /**
     * Get control info at current cursor position.
     * Must be called from display thread (inside syncExec).
     */
    public java.util.Map<String, Object> getControlAtCursor(App app) {
        Point pos = app.getDisplay().getCursorLocation();
        int cursorX = pos.x;
        int cursorY = pos.y;

        Shell activeWindow = getActiveShell(app);

        // Enumerate all controls
        java.util.List<java.util.Map<String, Object>> controls = new java.util.ArrayList<>();
        ControlWalker.walkControls(app, activeWindow, controls);

        // Also check menu items
        Menu menuBar = activeWindow.getMenuBar();
        if (menuBar != null) {
            java.util.List<java.util.Map<String, Object>> menuItems = new java.util.ArrayList<>();
            MenuWalker.walkMenuBar(activeWindow, menuBar, menuItems);
            controls.addAll(menuItems);
        }

        // Find smallest control containing cursor
        java.util.Map<String, Object> best = null;
        int bestArea = Integer.MAX_VALUE;

        for (java.util.Map<String, Object> ctrl : controls) {
            int x = (int) ctrl.get("x");
            int y = (int) ctrl.get("y");
            int w = (int) ctrl.get("width");
            int h = (int) ctrl.get("height");

            if (cursorX >= x && cursorX < x + w && cursorY >= y && cursorY < y + h) {
                int area = w * h;
                if (area < bestArea) {
                    bestArea = area;
                    best = ctrl;
                }
            }
        }

        java.util.Map<String, Object> result;
        if (best != null) {
            result = new java.util.HashMap<>(best);
        } else {
            result = new java.util.HashMap<>();
            result.put("type", "∅");
        }
        result.put("cursorX", cursorX);
        result.put("cursorY", cursorY);

        return result;
    }

    /**
     * Get control info at cursor with full path from shell to leaf.
     * Must be called from display thread (inside syncExec).
     */
    public java.util.Map<String, Object> getControlAtCursorWithPath(App app) {
        Display display = app.getDisplay();
        Shell shell = app.getShell();

        int[] pos = com.sodol.infra.windows.User32.GetPhysicalCursorPos();
        if (pos == null) return null;

        // Physical cursor position
        int cursorX = pos[0];
        int cursorY = pos[1];

        Shell activeWindow = getActiveShell(app);
        Rectangle shellBounds = MouseHelpers.normalize(app, shell.getBounds());

        // Check popup menus first (menus use physical coords from Win32)
        java.util.Map<String, Object> menuItemAtCursor = MenuWalker.findMenuItemAtCursor(app, cursorX, cursorY);

        java.util.List<java.util.Map<String, Object>> path;
        if (menuItemAtCursor != null) {
            path = new java.util.ArrayList<>();
            java.util.Map<String, Object> shellEntry = new java.util.LinkedHashMap<>();
            shellEntry.put("type", "Shell");
            shellEntry.put("x", shellBounds.x);
            shellEntry.put("y", shellBounds.y);
            shellEntry.put("width", shellBounds.width);
            shellEntry.put("height", shellBounds.height);
            path.add(shellEntry);
            path.add(menuItemAtCursor);
        } else {
            // Tree now returns physical coords, match with physical cursor
            java.util.Map<String, Object> tree = ControlWalker.walkControlsAsTree(app, activeWindow);
            path = findPathToPoint(tree, cursorX, cursorY);
        }
        Rectangle activeWindowBounds = MouseHelpers.normalize(app, activeWindow.getBounds());
        Rectangle displayBounds = MouseHelpers.normalize(app, display.getBounds());

        java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("cursorX", cursorX);
        result.put("cursorY", cursorY);
        result.put("dpiScaleX", app.getDpiScaleX());
        result.put("dpiScaleY", app.getDpiScaleY());
        result.put("shellTitle", shell.getText());
        result.put("shellBounds", boundsToMap(shellBounds));
        result.put("activeWindowTitle", activeWindow.getText());
        result.put("activeWindowBounds", boundsToMap(activeWindowBounds));
        result.put("isDialog", activeWindow != shell);
        result.put("displayBounds", java.util.Map.of(
                "width", displayBounds.width,
                "height", displayBounds.height
        ));
        result.put("path", path != null ? path : new java.util.ArrayList<>());

        return result;
    }

    // ========== Path Finding ==========

    /**
     * Build control path for a coordinate.
     * Checks popup menus first, then falls back to control tree.
     * Must be called from display thread.
     */
    public static java.util.List<java.util.Map<String, Object>> buildPathForPoint(
            App app, Shell shell, Shell activeWindow, int x, int y) {

        // Check popup menus first
        java.util.Map<String, Object> menuItem = MenuWalker.findMenuItemAtCursor(app, x, y);
        if (menuItem != null) {
            java.util.List<java.util.Map<String, Object>> path = new java.util.ArrayList<>();
            Rectangle bounds = shell.getBounds();
            var shellEntry = new java.util.LinkedHashMap<String, Object>();
            shellEntry.put("type", "Shell");
            shellEntry.putAll(boundsToMap(bounds));
            path.add(shellEntry);
            path.add(menuItem);
            return path;
        }

        // Fall back to control tree
        java.util.Map<String, Object> tree = ControlWalker.walkControlsAsTree(app, activeWindow);
        return findPathToPoint(tree, x, y);
    }

    /**
     * Recursively find path from node to point.
     */
    public static java.util.List<java.util.Map<String, Object>> findPathToPoint(
            java.util.Map<String, Object> node, int x, int y) {

        int nx = (int) node.get("x");
        int ny = (int) node.get("y");
        int nw = (int) node.get("width");
        int nh = (int) node.get("height");

        if (x < nx || x >= nx + nw || y < ny || y >= ny + nh) {
            return null;
        }

        java.util.Map<String, Object> pathEntry = new java.util.LinkedHashMap<>();
        pathEntry.put("type", node.get("type"));
        if (node.containsKey("text")) {
            pathEntry.put("text", node.get("text"));
        }
        pathEntry.put("x", nx);
        pathEntry.put("y", ny);
        pathEntry.put("width", nw);
        pathEntry.put("height", nh);

        java.util.List<java.util.Map<String, Object>> path = new java.util.ArrayList<>();
        path.add(pathEntry);

        @SuppressWarnings("unchecked")
        java.util.List<java.util.Map<String, Object>> children =
                (java.util.List<java.util.Map<String, Object>>) node.get("children");

        if (children != null) {
            for (java.util.Map<String, Object> child : children) {
                java.util.List<java.util.Map<String, Object>> childPath = findPathToPoint(child, x, y);
                if (childPath != null) {
                    path.addAll(childPath);
                    break;
                }
            }
        }

        return path;
    }

    // ========== Manual/Help Text ==========

    private String cachedManual = null;

    /**
     * Get manual text from docs/debug_api_manual.md.
     * Cached after first load.
     */
    public String getManualText(App app) {
        if (cachedManual == null) {
            Path manualPath = app.getWorkingDirectory().resolve("docs/debug_api_manual.md");
            try {
                cachedManual = Files.readString(manualPath);
                log.debug("Loaded manual from {}", manualPath);
            } catch (IOException e) {
                log.warn("Failed to load manual from {}: {}", manualPath, e.getMessage());
                cachedManual = "# Debug API Manual\n\nManual file not found: " + manualPath +
                               "\n\nSee docs/debug_api_manual.md";
            }
        }
        return cachedManual;
    }
}
