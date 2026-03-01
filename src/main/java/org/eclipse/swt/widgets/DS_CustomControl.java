package org.eclipse.swt.widgets;

import org.eclipse.swt.internal.win32.LRESULT;

/**
 * Base class for custom controls that need to extend SWT Composite from outside
 * the org.eclipse.swt.widgets package.
 *
 * <p>Extends Composite to get proper window procedure handling. Composite provides
 * the correct callWindowProc() implementation needed for SWT event processing.</p>
 *
 * <h2>Usage</h2>
 * <pre>
 * public class MyCustomControl extends DS_CustomControl {
 *     public MyCustomControl(Composite parent, int style) {
 *         super(parent, style);
 *     }
 * }
 * </pre>
 *
 * @since japp 2026-01-20
 */
public class DS_CustomControl extends Composite {

    /**
     * Constructs a new instance of this class given its parent and a style value.
     *
     * @param parent a composite control which will be the parent of the new instance
     * @param style the style of control to construct
     */
    public DS_CustomControl(Composite parent, int style) {
        super(parent, style);
    }

    @Override
    protected void checkSubclass() {
        // Allow subclassing from any package
    }

    /**
     * Intercepts the package-private WM_MOUSEACTIVATE and delegates
     * to the protected handleMouseActivate so subclasses outside this
     * package can control activation behavior.
     */
    @Override
    LRESULT WM_MOUSEACTIVATE(long wParam, long lParam) {
        return handleMouseActivate(wParam, lParam);
    }

    /**
     * Called when the user clicks this control while its parent shell is inactive.
     * Override to control whether the click activates the parent shell.
     *
     * <p>Return {@code null} for default behavior (shell activates normally).
     * Return {@code new LRESULT(OS.MA_NOACTIVATE)} to prevent activation
     * while still receiving the click.
     *
     * @param wParam handle to the top-level parent window
     * @param lParam low word: hit-test value; high word: mouse message identifier
     * @return LRESULT or null for default handling
     */
    protected LRESULT handleMouseActivate(long wParam, long lParam) {
        return null;
    }
}
