package org.eclipse.swt.widgets;

import org.eclipse.swt.internal.win32.TCHAR;

/**
 * Base class for custom controls that need to extend SWT Control from outside
 * the org.eclipse.swt.widgets package.
 *
 * <p>SWT's Control class has package-private abstract methods (windowClass, windowProc)
 * that cannot be overridden from outside this package. This class provides the
 * default implementations, allowing subclasses in any package to extend it.</p>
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
public class DS_CustomControl extends Control {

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
    TCHAR windowClass() {
        return display.windowClass;
    }

    @Override
    long windowProc() {
        return display.windowProc;
    }

    @Override
    protected void checkSubclass() {
        // Allow subclassing from any package
    }
}
