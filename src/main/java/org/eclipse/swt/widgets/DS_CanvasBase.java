package org.eclipse.swt.widgets;

import org.eclipse.swt.internal.win32.LRESULT;
import org.eclipse.swt.internal.win32.OS;
import org.eclipse.swt.internal.win32.PAINTSTRUCT;

/**
 * Base class for custom canvas implementations that need direct control over
 * the Windows paint cycle.
 *
 * <p>Extends Canvas and provides protected hook methods that subclasses can override
 * to intercept WM_PAINT, WM_ERASEBKGND, and WM_SIZE messages before SWT processes them.</p>
 *
 * <p>This enables alternative rendering backends (like Direct2D) that need to handle
 * painting directly rather than through SWT's GC.</p>
 *
 * <h2>Usage</h2>
 * <pre>
 * public class MyCanvas extends DS_CanvasBase {
 *     public MyCanvas(Composite parent, int style) {
 *         super(parent, style);
 *     }
 *
 *     {@literal @}Override
 *     protected boolean handlePaint(long

hwnd) {
 *         // Your custom paint code here
 *         // Return true if you handled painting, false to let SWT handle it
 *         return true;
 *     }
 * }
 * </pre>
 *
 * @since japp 2026-01-27
 */
public class DS_CanvasBase extends Canvas {

    /**
     * Constructs a new instance of this class given its parent and a style value.
     *
     * @param parent a composite control which will be the parent
     * @param style the style of control to construct
     */
    public DS_CanvasBase(Composite parent, int style) {
        super(parent, style);
    }

    @Override
    protected void checkSubclass() {
        // Allow subclassing from any package
    }

    /**
     * Returns the native window handle (HWND) for this control.
     *
     * @return the HWND as a long
     */
    public long getHwnd() {
        return handle;
    }

    @Override
    LRESULT WM_PAINT(long wParam, long lParam) {
        if (handlePaint(handle)) {
            return LRESULT.ZERO;
        }
        return super.WM_PAINT(wParam, lParam);
    }

    @Override
    LRESULT WM_ERASEBKGND(long wParam, long lParam) {
        if (handleEraseBackground(handle, wParam)) {
            return LRESULT.ONE;  // Tell Windows we handled it
        }
        return super.WM_ERASEBKGND(wParam, lParam);
    }

    @Override
    LRESULT WM_SIZE(long wParam, long lParam) {
        int width = OS.LOWORD(lParam);
        int height = OS.HIWORD(lParam);
        handleResize(handle, width, height);
        return super.WM_SIZE(wParam, lParam);
    }

    // ========================================================================
    // Protected hooks for subclasses
    // ========================================================================

    /**
     * Called when WM_PAINT is received.
     *
     * <p>Subclasses should override this to perform custom painting.
     * If this method returns true, SWT's paint handling is bypassed entirely.</p>
     *
     * <p>When overriding, you must call BeginPaint/EndPaint yourself:</p>
     * <pre>
     * {@literal @}Override
     * protected boolean handlePaint(long hwnd) {
     *     PAINTSTRUCT ps = new PAINTSTRUCT();
     *     OS.BeginPaint(hwnd, ps);
     *     try {
     *         // Your rendering code here
     *     } finally {
     *         OS.EndPaint(hwnd, ps);
     *     }
     *     return true;
     * }
     * </pre>
     *
     * @param hwnd the window handle
     * @return true if paint was handled, false to let SWT handle it
     */
    protected boolean handlePaint(long hwnd) {
        return false;  // Default: let SWT handle it
    }

    /**
     * Called when WM_ERASEBKGND is received.
     *
     * <p>Subclasses should override this and return true to prevent Windows
     * from erasing the background (recommended when using custom rendering
     * that fills the entire area).</p>
     *
     * @param hwnd the window handle
     * @param hdc the device context handle for erasing
     * @return true if handled (prevents default erase), false to let SWT/Windows handle it
     */
    protected boolean handleEraseBackground(long hwnd, long hdc) {
        return false;  // Default: let SWT handle it
    }

    /**
     * Called when WM_SIZE is received, before SWT processes it.
     *
     * <p>Subclasses should override this to handle size changes, such as
     * resizing render targets or recalculating layouts.</p>
     *
     * <p>Note: SWT's size handling always runs after this method.</p>
     *
     * @param hwnd the window handle
     * @param width new width in pixels
     * @param height new height in pixels
     */
    protected void handleResize(long hwnd, int width, int height) {
        // Default: do nothing, SWT will handle resize event
    }

    // ========================================================================
    // Utility methods for subclasses
    // ========================================================================

    /**
     * Begins a paint operation. Must be paired with {@link #endPaint}.
     *
     * @param ps PAINTSTRUCT to receive paint information
     * @return the device context (HDC) for painting
     */
    protected long beginPaint(PAINTSTRUCT ps) {
        return OS.BeginPaint(handle, ps);
    }

    /**
     * Ends a paint operation started with {@link #beginPaint}.
     *
     * @param ps the same PAINTSTRUCT passed to beginPaint
     */
    protected void endPaint(PAINTSTRUCT ps) {
        OS.EndPaint(handle, ps);
    }
}
