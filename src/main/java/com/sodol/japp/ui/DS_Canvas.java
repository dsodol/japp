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
 * SWT Canvas with WinAPI-based drawing.
 *
 * <p>Provides convenient methods for direct GDI32 drawing without
 * requiring clients to know FFM or WinAPI details.</p>
 *
 * <h2>Usage</h2>
 * <pre>
 * public class MyCanvas extends DS_Canvas {
 *     protected void paint() {
 *         super.paint();  // fills background
 *         fillRect(10, 10, 100, 50, 255, 0, 0);  // red rectangle
 *     }
 * }
 * </pre>
 */
public class DS_Canvas extends Canvas {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Background color (Windows COLORREF format: 0x00BBGGRR)
    protected int backgroundColor = GDI32.RGB(255, 255, 255);  // white

    // Physical dimensions (from WinAPI, not SWT)
    protected int physicalWidth;
    protected int physicalHeight;

    // Paint state (valid only during paint cycle)
    protected MemorySegment currentHdc;
    protected org.eclipse.swt.graphics.GC currentGC;

    public DS_Canvas(Composite parent, int style) {
        super(parent, style | SWT.DOUBLE_BUFFERED);

        addListener(SWT.Paint, e -> {
            currentGC = e.gc;
            long hdc = currentGC.prepareAndGetHandle(true);
            currentHdc = MemorySegment.ofAddress(hdc);
            updatePhysicalDimensions();
            paint();
            currentHdc = null;
            currentGC = null;
        });

        addListener(SWT.Resize, e -> updatePhysicalDimensions());

        log.trace("DS_Canvas created");
    }

    /**
     * Set background color. Takes effect on next paint.
     */
    public void setBackgroundColor(int r, int g, int b) {
        this.backgroundColor = GDI32.RGB(r, g, b);
        redraw();
    }

    /**
     * Override to draw content. Default fills canvas with background color.
     * Call super.paint() first, then draw your content.
     */
    protected void paint() {
        fillBackground();
    }

    /**
     * Fill a rectangle with the specified color.
     * Only valid during paint().
     *
     * @param x      Left edge
     * @param y      Top edge
     * @param width  Width in pixels
     * @param height Height in pixels
     * @param r      Red (0-255)
     * @param g      Green (0-255)
     * @param b      Blue (0-255)
     */
    public void fillRect(int x, int y, int width, int height, int r, int g, int b) {
        if (currentHdc == null) return;

        MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
        GDI32.SelectObject(currentHdc, dcBrush);
        GDI32.SetDCBrushColor(currentHdc, GDI32.RGB(r, g, b));

        MemorySegment nullPen = GDI32.GetStockObject(GDI32.NULL_PEN);
        GDI32.SelectObject(currentHdc, nullPen);

        // +1 because GDI32.Rectangle excludes right/bottom edge
        GDI32.Rectangle(currentHdc, x, y, x + width + 1, y + height + 1);
    }

    /**
     * Get canvas width in pixels.
     */
    public int getCanvasWidth() {
        return physicalWidth;
    }

    /**
     * Get canvas height in pixels.
     */
    public int getCanvasHeight() {
        return physicalHeight;
    }

    protected void fillBackground() {
        if (currentHdc == null) return;

        MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
        GDI32.SelectObject(currentHdc, dcBrush);
        GDI32.SetDCBrushColor(currentHdc, backgroundColor);

        MemorySegment nullPen = GDI32.GetStockObject(GDI32.NULL_PEN);
        GDI32.SelectObject(currentHdc, nullPen);

        GDI32.Rectangle(currentHdc, 0, 0, physicalWidth + 1, physicalHeight + 1);
    }

    protected void updatePhysicalDimensions() {
        int[] rect = User32.GetClientRect(handle);
        if (rect != null) {
            physicalWidth = rect[2];
            physicalHeight = rect[3];
        }
    }

    @Override
    protected void checkSubclass() {
        // Allow subclassing
    }
}
