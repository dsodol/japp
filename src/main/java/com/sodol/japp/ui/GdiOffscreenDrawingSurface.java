package com.sodol.japp.ui;

import com.sodol.infra.windows.GDI32;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;

/**
 * Offscreen drawing surface backed by a Win32 memory DC and DIB section.
 *
 * <p>Extends {@link GdiDrawingSurface} to provide a self-contained bitmap
 * that can be drawn to without an SWT window or paint event. Useful for
 * headless rendering, testing, and offscreen composition.</p>
 *
 * <p>Usage:
 * <pre>
 *     var surface = GdiOffscreenDrawingSurface.create(800, 600);
 *     surface.beginPaint();
 *     surface.fillBackground(GDI32.RGB(255, 255, 255));
 *     // ... draw content ...
 *     int pixel = surface.getPixelAt(100, 50);  // read back
 *     surface.dispose();
 * </pre>
 *
 * <p>The bitmap is top-down (origin at top-left) with 32-bit BGRA pixels.
 * DPI scaling is queried from the system via {@code GetDeviceCaps}.</p>
 */
public class GdiOffscreenDrawingSurface extends GdiDrawingSurface {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final MemorySegment memDC;
    private GDI32.DIBSectionResult dibResult;
    private MemorySegment previousBitmap;

    /**
     * Create an offscreen drawing surface.
     *
     * @param width  Bitmap width in pixels
     * @param height Bitmap height in pixels
     * @return New offscreen surface with system DPI scaling
     */
    public static GdiOffscreenDrawingSurface create(int width, int height) {
        MemorySegment memDC = GDI32.CreateCompatibleDC();
        int dpiX = GDI32.GetDeviceCaps(memDC, GDI32.LOGPIXELSX);
        int dpiY = GDI32.GetDeviceCaps(memDC, GDI32.LOGPIXELSY);
        log.debug("Offscreen surface: {}x{}, DPI: {}x{}", width, height, dpiX, dpiY);
        return new GdiOffscreenDrawingSurface(memDC, dpiX / 96.0, dpiY / 96.0, width, height);
    }

    private GdiOffscreenDrawingSurface(MemorySegment memDC, double dpiScaleX, double dpiScaleY,
                                       int width, int height) {
        super(dpiScaleX, dpiScaleY);
        this.memDC = memDC;

        // Create top-down DIB section (negative height = top-down)
        this.dibResult = GDI32.CreateDIBSection(memDC, width, -height, arena);
        if (dibResult == null) {
            GDI32.DeleteDC(memDC);
            throw new RuntimeException("CreateDIBSection failed for " + width + "x" + height);
        }

        this.previousBitmap = GDI32.SelectObject(memDC, dibResult.bitmap());
        GDI32.SetBkMode(memDC, GDI32.TRANSPARENT);

        setPhysicalWidth(width);
        setPhysicalHeight(height);

        log.debug("GdiOffscreenDrawingSurface created: {}x{}, dpiScale: {}x{}",
                width, height, dpiScaleX, dpiScaleY);
    }

    /**
     * Begin a paint cycle. Call this before any drawing operations.
     * Sets the memory DC as the active HDC for all inherited draw methods.
     */
    public void beginPaint() {
        startFrame(memDC);
    }

    /**
     * Resize the backing bitmap. Deselects the current bitmap, deletes it,
     * creates a new DIB section at the requested size, and selects it into the DC.
     * All registered fonts remain valid — they are independent of the selected bitmap.
     *
     * @param width  New width in pixels
     * @param height New height in pixels
     */
    public void resize(int width, int height) {
        // Deselect current bitmap and delete it
        GDI32.SelectObject(memDC, previousBitmap);
        GDI32.DeleteObject(dibResult.bitmap());

        // Create new DIB section (negative height = top-down)
        this.dibResult = GDI32.CreateDIBSection(memDC, width, -height, arena);
        if (dibResult == null) {
            throw new RuntimeException("CreateDIBSection failed during resize for " + width + "x" + height);
        }

        this.previousBitmap = GDI32.SelectObject(memDC, dibResult.bitmap());
        GDI32.SetBkMode(memDC, GDI32.TRANSPARENT);

        setPhysicalWidth(width);
        setPhysicalHeight(height);

        log.debug("GdiOffscreenDrawingSurface resized to {}x{}", width, height);
    }

    /**
     * Get the raw pixel buffer. Layout is BGRA, 4 bytes per pixel,
     * row-major, top-down (first pixel is top-left).
     *
     * @return MemorySegment backed by the DIB section pixel data
     */
    public MemorySegment getPixels() {
        return dibResult.pixels();
    }

    /**
     * Read a single pixel as a packed BGRA int.
     *
     * @param x X coordinate (0-based, from left)
     * @param y Y coordinate (0-based, from top)
     * @return Packed pixel value (BGRA layout in memory)
     */
    public int getPixelAt(int x, int y) {
        long offset = ((long) y * getPhysicalWidth() + x) * 4;
        return dibResult.pixels().get(ValueLayout.JAVA_INT, offset);
    }

    @Override
    public void dispose() {
        GDI32.SelectObject(memDC, previousBitmap);
        GDI32.DeleteObject(dibResult.bitmap());
        GDI32.DeleteDC(memDC);
        super.dispose();
        log.debug("GdiOffscreenDrawingSurface disposed");
    }
}
