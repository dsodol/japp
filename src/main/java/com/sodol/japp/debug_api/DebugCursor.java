package com.sodol.japp.debug_api;

import com.sodol.infra.windows.User32;
import com.sodol.japp.core.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Cursor;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Debug cursor overlay for high-visibility cursor tracking.
 * Creates a click-through layered window that follows the mouse cursor.
 *
 * Uses Win32 UpdateLayeredWindow for true per-pixel transparency.
 * The cursor image (bitmap) is provided by DebugCursorImage.
 *
 * Lifecycle:
 * - Create with DebugCursorImage reference
 * - activate() creates shell and starts tracking
 * - deactivate() stops tracking and disposes shell
 * - Image persists across activate/deactivate cycles
 */
public class DebugCursor {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int UPDATE_INTERVAL_MS = 16;  // ~60 FPS

    private final DebugCursorImage image;
    private Display display;
    private Shell overlayShell;
    private boolean active = false;
    private Runnable trackingRunnable;

    // For hiding system cursor when debug cursor is active
    private Cursor invisibleCursor;
    private Cursor savedCursor;

    protected final App app;

    public App getApp() {
        return app;
    }


    /**
     * Create a debug cursor that will use the provided image.
     *
     * @param app   The application instance
     * @param image Pre-created cursor image (bitmap resource)
     */
    public DebugCursor(App app, DebugCursorImage image) {
        this.app = app;
        this.image = image;
    }

    /**
     * Activate the debug cursor overlay.
     * Creates the shell, applies layered window styles, and starts position tracking.
     *
     * @param display SWT display for shell creation and timer
     */
    public void activate(Display display) {
        log.trace("activate() called, current state: active={}", active);
        if (active) {
            log.debug("Debug cursor already active");
            return;
        }

        if (image == null || !image.isCreated()) {
            log.error("Cannot activate debug cursor: image not created (image={}, isCreated={})",
                    image, image != null ? image.isCreated() : "N/A");
            return;
        }

        this.display = display;
        log.trace("Creating overlay shell...");

        // Create overlay shell (no trim, always on top)
        overlayShell = new Shell(display, SWT.NO_TRIM | SWT.ON_TOP);
        overlayShell.setSize(image.getSize(), image.getSize());

        // Get native window handle
        long hwnd = overlayShell.handle;
        log.trace("Overlay shell created, hwnd=0x{}", Long.toHexString(hwnd));

        // Set extended window styles for layered, click-through window
        int exStyle = User32.GetWindowLong(hwnd, User32.GWL_EXSTYLE);
        int newExStyle = exStyle | User32.WS_EX_LAYERED | User32.WS_EX_TRANSPARENT | User32.WS_EX_TOOLWINDOW;
        User32.SetWindowLong(hwnd, User32.GWL_EXSTYLE, newExStyle);
        log.trace("Set extended style: 0x{} -> 0x{}", Integer.toHexString(exStyle), Integer.toHexString(newExStyle));

        // Apply the bitmap via UpdateLayeredWindow
        log.trace("Calling UpdateLayeredWindow (memoryDC={}, size={})", image.getMemoryDC(), image.getSize());
        boolean success = User32.UpdateLayeredWindow(
                hwnd,
                image.getMemoryDC(),
                image.getSize(),
                image.getSize(),
                0, 0  // source offset
        );

        if (!success) {
            log.error("UpdateLayeredWindow failed for hwnd=0x{}", Long.toHexString(hwnd));
            overlayShell.dispose();
            return;
        }
        log.trace("UpdateLayeredWindow succeeded");

        // Position at current cursor location before showing
        int[] pos = User32.GetPhysicalCursorPos();
        if (pos != null) {
            int half = image.getSize() / 2;
            overlayShell.setLocation(pos[0] - half, pos[1] - half);
            log.trace("Initial position: ({}, {})", pos[0] - half, pos[1] - half);
        }

        // Create tracking runnable
        trackingRunnable = this::onTimer;

        // Start
        active = true;
        overlayShell.open();
        display.timerExec(UPDATE_INTERVAL_MS, trackingRunnable);
        log.trace("Overlay shell opened, timer started");

        // Hide system cursor on main shell
        hideSystemCursor();

        log.info("Debug cursor activated (hwnd=0x{}, size={})", Long.toHexString(hwnd), image.getSize());
    }

    /**
     * Hide the system cursor on the main shell.
     * Creates an invisible cursor if needed.
     */
    private void hideSystemCursor() {
        if (invisibleCursor == null) {
            ImageData cursorData = new ImageData(1, 1, 1,
                    new PaletteData(new RGB[] { new RGB(255, 255, 255) }));
            cursorData.transparentPixel = 0;
            invisibleCursor = new Cursor(display, cursorData, 0, 0);
        }

        Shell mainShell = this.getApp().getShell();
        if (mainShell != null && !mainShell.isDisposed()) {
            savedCursor = mainShell.getCursor();
            mainShell.setCursor(invisibleCursor);
        }
    }

    /**
     * Timer callback - update cursor position.
     */
    private void onTimer() {
        if (!active || overlayShell == null || overlayShell.isDisposed()) {
            return;
        }

        updatePosition();
        display.timerExec(UPDATE_INTERVAL_MS, trackingRunnable);
    }

    /**
     * Update overlay position to follow cursor.
     * Uses SetWindowPos for efficiency (bypasses SWT event dispatching).
     */
    private void updatePosition() {
        if (overlayShell.isDisposed()) return;

        int[] pos = User32.GetPhysicalCursorPos();
        if (pos != null) {
            int half = image.getSize() / 2;
            int x = pos[0] - half;
            int y = pos[1] - half;

            // Use SetWindowPos for faster updates (keep topmost, no resize, no activation)
            User32.SetWindowPos(
                    overlayShell.handle,
                    User32.HWND_TOPMOST,
                    x, y,
                    0, 0,  // size ignored due to SWP_NOSIZE
                    User32.SWP_NOSIZE | User32.SWP_NOACTIVATE
            );
        }
    }

    /**
     * Deactivate the debug cursor overlay.
     * Stops tracking and disposes the shell. The image is kept for reuse.
     */
    public void deactivate() {
        log.trace("deactivate() called, current state: active={}", active);
        if (!active) {
            return;
        }

        active = false;

        // Restore system cursor
        restoreSystemCursor();

        if (overlayShell != null && !overlayShell.isDisposed()) {
            overlayShell.dispose();
            log.trace("Overlay shell disposed");
        }
        overlayShell = null;

        log.info("Debug cursor deactivated");
    }

    /**
     * Restore the system cursor on the main shell.
     */
    private void restoreSystemCursor() {
        Shell mainShell = this.getApp().getShell();
        if (mainShell != null && !mainShell.isDisposed()) {
            mainShell.setCursor(savedCursor);
        }
        savedCursor = null;
    }

    /**
     * Check if the debug cursor is currently active.
     */
    public boolean isActive() {
        return active;
    }

    /**
     * Dispose resources. Call when shutting down.
     */
    public void dispose() {
        deactivate();
        if (invisibleCursor != null && !invisibleCursor.isDisposed()) {
            invisibleCursor.dispose();
            invisibleCursor = null;
        }
    }
}
