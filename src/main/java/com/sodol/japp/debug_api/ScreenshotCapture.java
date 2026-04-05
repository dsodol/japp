package com.sodol.japp.debug_api;

import com.sodol.japp.core.App;
import com.sodol.infra.windows.User32;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Screenshot capture utilities for Debug API.
 * Provides screenshot and UI state capture.
 */
public class ScreenshotCapture {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static Path screenshotsDir;

    public static void setScreenshotsDir(Path dir) {
        screenshotsDir = dir;
    }

    public static Path getScreenshotsDir() {
        return screenshotsDir;
    }


    /**
     * Capture screenshot of the application window.
     * Must be called from display thread (inside syncExec).
     * Returns path to screenshot file, or null on error.
     */
    public static String captureScreenshotData(App app) {
        return captureScreenshotData(app, false);
    }

    /**
     * Capture screenshot of the application window or full screen.
     * Must be called from display thread (inside syncExec).
     * Returns path to screenshot file, or null on error.
     */
    public static String captureScreenshotData(App app, boolean fullscreen) {
        Display display = app.getDisplay();
        try {
            Rectangle bounds;
            if (fullscreen) {
                // Capture entire primary monitor
                bounds = display.getPrimaryMonitor().getBounds();
            } else {
                bounds = app.getShell().getBounds();
            }
            String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS"));

            Image image = new Image(display, bounds.width, bounds.height);
            GC gc = new GC(display);
            gc.copyArea(image, bounds.x, bounds.y);
            gc.dispose();

            String filename = (fullscreen ? "fullscreen_" : "screenshot_") + timestamp + ".png";
            Path screenshotPath = screenshotsDir.resolve(filename);
            ImageLoader loader = new ImageLoader();
            loader.data = new ImageData[]{image.getImageData()};
            loader.save(screenshotPath.toString(), SWT.IMAGE_PNG);
            image.dispose();

            return screenshotPath.toString();
        } catch (Exception e) {
            log.error("Screenshot capture failed", e);
            return null;
        }
    }

    /**
     * Capture UI state with paths from source to target coordinates.
     * Must be called from display thread (inside syncExec).
     * Returns screenshot, mouse position, and two paths (from/to).
     */
    public static java.util.Map<String, Object> captureUIStateWithPaths(App app, int fromX, int fromY, int toX, int toY) {
        Shell shell = app.getShell();
        var state = new java.util.LinkedHashMap<String, Object>();

        // Screenshot
        String screenshotPath = captureScreenshotData(app);
        if (screenshotPath != null) {
            state.put("screenshot", screenshotPath);
        }

        // Mouse position (current, physical coords)
        int[] cursor = User32.GetPhysicalCursorPos();
        int cursorX = cursor != null ? cursor[0] : 0;
        int cursorY = cursor != null ? cursor[1] : 0;
        state.put("mouse", java.util.Map.of("x", cursorX, "y", cursorY));

        Shell activeWindow = DebugApiUtils.getActiveShell(app);

        // Build paths for from/to coordinates
        state.put("fromPath", DebugApiUtils.buildPathForPoint(app, shell, activeWindow, fromX, fromY));
        state.put("toPath", DebugApiUtils.buildPathForPoint(app, shell, activeWindow, toX, toY));

        return state;
    }

    /**
     * Legacy captureUIState for backwards compatibility.
     * Returns paths at current cursor position.
     */
    public static java.util.Map<String, Object> captureUIState(App app) {
        int[] cursor = User32.GetPhysicalCursorPos();
        int cursorX = cursor != null ? cursor[0] : 0;
        int cursorY = cursor != null ? cursor[1] : 0;
        return captureUIStateWithPaths(app, cursorX, cursorY, cursorX, cursorY);
    }
}
