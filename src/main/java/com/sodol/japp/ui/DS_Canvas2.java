package com.sodol.japp.ui;

import com.sodol.japp.ui.d2d.D2D_DrawingSurface;
import com.sodol.japp.ui.d2d.D2D_FontRef;
import org.eclipse.swt.internal.win32.PAINTSTRUCT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DS_CanvasBase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;

/**
 * Direct2D-based canvas with backend switching capability.
 *
 * <p>This canvas uses Direct2D for hardware-accelerated rendering and DirectWrite
 * for text. It supports transparent font handling across backend switches through
 * wrapper font references.</p>
 *
 * <h2>Usage</h2>
 * <pre>
 * public class MyCanvas extends DS_Canvas2 {
 *     public MyCanvas(Composite parent, int style, LogicalFontData defaultFont) {
 *         super(parent, style, defaultFont);
 *     }
 *
 *     {@literal @}Override
 *     protected void paint(IDrawingSurface surface) {
 *         surface.fillBackground();
 *         surface.setTextColor(0, 0, 0);
 *         surface.drawText(10, 10, "Hello Direct2D!");
 *     }
 * }
 * </pre>
 */
public class DS_Canvas2 extends DS_CanvasBase implements IFontRefProvider {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Wrapper font reference that survives backend switches.
     * Delegates to the current backend's font reference.
     */
    public class WrapperFontRef implements IFontRef {
        private final LogicalFontData data;
        private IFontRef backendRef;

        WrapperFontRef(LogicalFontData data) {
            this.data = data;
            rebind();
        }

        void rebind() {
            try {
                if (surface != null) {
                    this.backendRef = surface.getOrCreateFontRef(data);
                }
            } catch (Exception e) {
                log.error("Error rebinding font", e);
                this.backendRef = null;
            }
        }

        @Override
        public String getName() {
            return backendRef != null ? backendRef.getName() : data.getName();
        }

        @Override
        public int getHeight() {
            try {
                return backendRef != null ? backendRef.getHeight() : data.getSize();
            } catch (Exception e) {
                return data.getSize();
            }
        }

        @Override
        public int getAscent() {
            try {
                return backendRef != null ? backendRef.getAscent() : Math.round(data.getSize() * 0.8f);
            } catch (Exception e) {
                return Math.round(data.getSize() * 0.8f);
            }
        }

        @Override
        public int getDescent() {
            try {
                return backendRef != null ? backendRef.getDescent() : Math.round(data.getSize() * 0.2f);
            } catch (Exception e) {
                return Math.round(data.getSize() * 0.2f);
            }
        }

        @Override
        public int[] getCharacterPositions(String text) {
            if (text == null || text.isEmpty()) {
                return new int[0];
            }
            try {
                if (backendRef != null) {
                    return backendRef.getCharacterPositions(text);
                }
            } catch (Exception e) {
                log.trace("getCharacterPositions failed, using fallback", e);
            }
            // Fallback: estimate positions
            int[] positions = new int[text.length()];
            int avgWidth = Math.round(data.getSize() * 0.6f);
            for (int i = 0; i < text.length(); i++) {
                positions[i] = i * avgWidth;
            }
            return positions;
        }

        @Override
        public boolean isBold() {
            return data.isBold();
        }

        @Override
        public boolean isItalic() {
            return data.isItalic();
        }

        /**
         * Gets the underlying backend font reference.
         */
        public IFontRef getBackendRef() {
            return backendRef;
        }

        /**
         * Gets the logical font data.
         */
        public LogicalFontData getLogicalFontData() {
            return data;
        }
    }

    // Backend
    private D2D_DrawingSurface surface;
    private boolean surfaceValid = false;

    // Font registry (wrapper refs that survive backend switches)
    private final Map<LogicalFontData, WrapperFontRef> fontRegistry = new HashMap<>();
    private WrapperFontRef defaultFontRef;
    private WrapperFontRef currentFontRef;

    // Default font specification
    private final LogicalFontData defaultFontData;

    // Dimensions
    private int width;
    private int height;

    /**
     * Creates a new DS_Canvas2 with Direct2D rendering.
     *
     * @param parent the parent composite
     * @param style the SWT style bits
     * @param defaultFontData the default font specification
     */
    public DS_Canvas2(Composite parent, int style, LogicalFontData defaultFontData) {
        super(parent, style);
        this.defaultFontData = defaultFontData;

        // Get initial size
        var size = getSize();
        this.width = Math.max(size.x, 1);
        this.height = Math.max(size.y, 1);

        // Create D2D surface
        createSurface();

        // Create default font
        defaultFontRef = getOrCreateWrapperFontRef(defaultFontData);
        currentFontRef = defaultFontRef;

        log.trace("DS_Canvas2 created with D2D backend, font: {}", defaultFontData);
    }

    private void createSurface() {
        if (surface != null) {
            surface.dispose();
        }

        try {
            surface = new D2D_DrawingSurface(getHwnd(), width, height, defaultFontData);
            surfaceValid = true;

            // Rebind all wrapper fonts to new backend
            for (WrapperFontRef ref : fontRegistry.values()) {
                ref.rebind();
            }

            log.trace("D2D surface created: {}x{}", width, height);
        } catch (Exception e) {
            log.error("Failed to create D2D surface", e);
            surfaceValid = false;
        }
    }

    // ========================================================================
    // Font management
    // ========================================================================

    private WrapperFontRef getOrCreateWrapperFontRef(LogicalFontData fontData) {
        return fontRegistry.computeIfAbsent(fontData, WrapperFontRef::new);
    }

    @Override
    public IFontRef getOrCreateFontRef(LogicalFontData fontData) {
        return getOrCreateWrapperFontRef(fontData);
    }

    @Override
    public IFontRef getOrCreateFontRef(String fontName, int height) {
        return getOrCreateFontRef(new LogicalFontData(fontName, height));
    }

    /**
     * Sets the current font for drawing.
     */
    public void setFont(IFontRef fontRef) {
        if (fontRef instanceof WrapperFontRef wrapper) {
            this.currentFontRef = wrapper;
            if (surface != null && wrapper.getBackendRef() != null) {
                surface.setFont(wrapper.getBackendRef());
            }
        }
    }

    /**
     * Gets the default font reference.
     */
    public WrapperFontRef getDefaultFont() {
        return defaultFontRef;
    }

    /**
     * Gets the current font reference.
     */
    public WrapperFontRef getCurrentFont() {
        return currentFontRef;
    }

    // ========================================================================
    // Paint handling
    // ========================================================================

    @Override
    protected boolean handlePaint(long hwnd) {
        if (!surfaceValid || surface == null) {
            return false;  // Let SWT handle it
        }

        PAINTSTRUCT ps = new PAINTSTRUCT();
        beginPaint(ps);
        try {
            // Set current font on surface
            if (currentFontRef != null && currentFontRef.getBackendRef() != null) {
                surface.setFont(currentFontRef.getBackendRef());
            }

            surface.beginDraw();
            try {
                paint(surface);
            } catch (Exception e) {
                // Never crash on paint errors
                log.error("Error in paint()", e);
            } finally {
                try {
                    if (!surface.endDraw()) {
                        // Render target lost, need to recreate
                        log.warn("D2D render target lost, recreating...");
                        surfaceValid = false;
                        getDisplay().asyncExec(this::createSurface);
                    }
                } catch (Exception e) {
                    log.error("Error in endDraw()", e);
                    surfaceValid = false;
                }
            }
        } catch (Exception e) {
            // Catch-all for any unexpected errors
            log.error("Unexpected error in handlePaint", e);
        } finally {
            endPaint(ps);
        }

        return true;
    }

    @Override
    protected boolean handleEraseBackground(long hwnd, long hdc) {
        // Prevent Windows from erasing - we'll fill the whole area ourselves
        return true;
    }

    @Override
    protected void handleResize(long hwnd, int width, int height) {
        if (width <= 0 || height <= 0) return;

        this.width = width;
        this.height = height;

        try {
            if (surface != null && surfaceValid) {
                surface.resize(width, height);
            }
        } catch (Exception e) {
            log.error("Error in handleResize", e);
            surfaceValid = false;
        }
    }

    /**
     * Override this method to perform custom painting.
     *
     * <p>The surface is already set up with beginDraw() called.
     * Typically you should call {@code surface.fillBackground()} first.</p>
     *
     * @param surface the drawing surface to paint on
     */
    protected void paint(IDrawingSurface surface) {
        surface.fillBackground();
    }

    // ========================================================================
    // Surface access
    // ========================================================================

    /**
     * Gets the underlying drawing surface.
     */
    public D2D_DrawingSurface getSurface() {
        return surface;
    }

    /**
     * Checks if the D2D surface is valid.
     */
    public boolean isSurfaceValid() {
        return surfaceValid;
    }

    // ========================================================================
    // Convenience drawing methods (delegates to surface)
    // ========================================================================

    /**
     * Gets text width using the current font.
     * Can be called outside paint cycle.
     */
    public int getTextWidth(String s) {
        if (surface != null && currentFontRef != null && currentFontRef.getBackendRef() != null) {
            surface.setFont(currentFontRef.getBackendRef());
            return surface.getTextWidth(s);
        }
        return 0;
    }

    /**
     * Gets text height using the current font.
     */
    public int getTextHeight() {
        return currentFontRef != null ? currentFontRef.getHeight() : 16;
    }

    // ========================================================================
    // Dispose
    // ========================================================================

    @Override
    public void dispose() {
        if (surface != null) {
            surface.dispose();
            surface = null;
        }
        fontRegistry.clear();
        super.dispose();
    }
}
