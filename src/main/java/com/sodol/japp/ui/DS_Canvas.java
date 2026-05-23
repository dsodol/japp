package com.sodol.japp.ui;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;

/**
 * SWT Canvas with WinAPI-based drawing, delegating to {@link GdiDrawingSurface}.
 *
 * <p>Bridges SWT's Canvas with the {@link IDrawingSurface} abstraction.
 * All drawing operations delegate to the internal GdiDrawingSurface.
 * Subclasses override {@link #paint()} to draw content.</p>
 * <p>
 * DO NOT USE SWT FUNCS TO DRAW OR GET MOUSE COORDS.
 */
public class DS_Canvas extends Canvas implements IDrawingSurface {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected GdiDrawingSurface gdiDrawingSurface;

    /**
     * Create a DS_Canvas with a default font. Size in LogicalFontData is raw pixels.
     */
    public DS_Canvas(Composite parent, int style, FontStyle fontStyleDefault) {
        this(parent, style, fontStyleDefault, 1.0, 1.0);
    }

    /**
     * Create a DS_Canvas with DPI scaling. Size in LogicalFontData is in points,
     * converted to pixels using: {@code pixelHeight = pointSize * 96 * dpiScaleY / 72}.
     */
    public DS_Canvas(Composite parent, int style, FontStyle fontStyleDefault,
                     double dpiScaleX, double dpiScaleY) {
        super(parent, style | SWT.DOUBLE_BUFFERED);

        gdiDrawingSurface = new GdiDrawingSurface(dpiScaleX, dpiScaleY);

        addListener(SWT.Paint, e -> {
            syncScrollToSurface();
            long hdc = e.gc.prepareAndGetHandle(true);
            gdiDrawingSurface.startFrame(MemorySegment.ofAddress(hdc));
            paint();
        });

        addListener(SWT.Resize, e -> updatePhysicalDimensions());

        log.trace("DS_Canvas created with font: {}, dpiScale: {}x{}", fontStyleDefault, dpiScaleX, dpiScaleY);
    }

    // =========================================================================
    // Paint
    // =========================================================================

    /**
     * Override to draw content. Default fills background with white.
     * Call super.paint() first, then draw your content.
     */
    public void paint() {
        fillBackground(GDI32.RGB(255, 255, 255));
    }

    // =========================================================================
    // SWT Integration
    // =========================================================================

    protected void updatePhysicalDimensions() {
        int[] rect = User32.GetClientRect(handle);
        if (rect != null) {
            gdiDrawingSurface.setPhysicalWidth(rect[2]);
            gdiDrawingSurface.setPhysicalHeight(rect[3]);
        }
    }

    private void syncScrollToSurface() {
        var hBar = getHorizontalBar();
        if (hBar != null) {
            gdiDrawingSurface.setScrollX(hBar.getSelection());
        }
        var vBar = getVerticalBar();
        if (vBar != null) {
            gdiDrawingSurface.setScrollY(vBar.getSelection());
        }
    }

    // =========================================================================
    // IDrawingSurface delegation
    // =========================================================================

    @Override
    public IFontRef getOrCreateFontRef(FontStyle fontStyle) {
        return gdiDrawingSurface.getOrCreateFontRef(fontStyle);
    }

    @Override
    public IFontRef getOrCreateFontRef(String fontName, int height) {
        return gdiDrawingSurface.getOrCreateFontRef(fontName, height);
    }

    @Override
    public void fillBackground(int colorRef) {
        gdiDrawingSurface.fillBackground(colorRef);
    }

    @Override
    public void fillRect(int x, int y, int width, int height, int colorRef) {
        gdiDrawingSurface.fillRect(x, y, width, height, colorRef);
    }

    @Override
    public void drawLine(int x1, int y1, int x2, int y2, int colorRef) {
        gdiDrawingSurface.drawLine(x1, y1, x2, y2, colorRef);
    }

    @Override
    public void drawRect(int x, int y, int width, int height, int lineWidth, int colorRef) {
        gdiDrawingSurface.drawRect(x, y, width, height, lineWidth, colorRef);
    }

    @Override
    public void drawChar(int x, int y, char c, int colorRef, IFontRef fontRef) {
        gdiDrawingSurface.drawChar(x, y, c, colorRef, fontRef);
    }

    /** Draw a char shrunk to fit a cell of {@code cellW}×{@code cellH} (centred). */
    public void drawCharFit(int x, int y, char c, int colorRef, IFontRef fontRef, int cellW, int cellH) {
        gdiDrawingSurface.drawCharFit(x, y, c, colorRef, fontRef, cellW, cellH);
    }

    @Override
    public void drawText(int x, int y, String s, int colorRef, IFontRef fontRef) {
        gdiDrawingSurface.drawText(x, y, s, colorRef, fontRef);
    }

    @Override
    public int getPhysicalWidth() {
        return gdiDrawingSurface.getPhysicalWidth();
    }

    @Override
    public int getPhysicalHeight() {
        return gdiDrawingSurface.getPhysicalHeight();
    }

    @Override
    public int getScrollX() {
        var bar = getHorizontalBar();
        return bar != null ? bar.getSelection() : 0;
    }

    @Override
    public int getScrollY() {
        var bar = getVerticalBar();
        return bar != null ? bar.getSelection() : 0;
    }

    // =========================================================================
    // Dispose
    // =========================================================================

    @Override
    public void dispose() {
        gdiDrawingSurface.dispose();
        super.dispose();
    }
}
