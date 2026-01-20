package org.eclipse.swt.widgets;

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
}
