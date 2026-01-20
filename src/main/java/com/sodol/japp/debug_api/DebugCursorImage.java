package com.sodol.japp.debug_api;

import com.sodol.infra.windows.GDI32;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;

/**
 * Manages the 32-bit ARGB bitmap for the debug cursor overlay.
 * Creates a crosshair image with transparent background using Win32 DIB section.
 *
 * This is a static resource: created once at startup, reused across
 * activate/deactivate cycles, disposed on app close.
 */
public class DebugCursorImage {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static final int SIZE = 32;
    private static final int HALF = SIZE / 2;  // 16 - center point
    private static final int LINE_WIDTH = 3;

    // Colors in BGRA format
    private static final int TRANSPARENT = 0x00000000;
    private static final int SHADOW_COLOR = 0xC8000000;     // Semi-transparent black (alpha=200)
    private static final int CROSSHAIR_COLOR = 0xFF0000FF;  // Solid red (BGRA: B=0, G=0, R=255, A=255)
    private static final int CENTER_COLOR = 0xFF000000;     // Solid black

    private Arena arena;
    private MemorySegment memDC;
    private MemorySegment bitmap;
    private MemorySegment pixels;
    private boolean created = false;

    /**
     * Create the bitmap and draw the crosshair.
     * Call this once during app initialization.
     */
    public void create() {
        if (created) {
            log.warn("DebugCursorImage already created");
            return;
        }

        // Use a global arena since this resource persists for app lifetime
        arena = Arena.ofConfined();

        // Create memory DC compatible with screen
        memDC = GDI32.CreateCompatibleDC();
        if (memDC.address() == 0) {
            log.error("Failed to create compatible DC");
            arena.close();
            return;
        }

        // Create 32-bit ARGB DIB section (negative height = top-down)
        GDI32.DIBSectionResult result = GDI32.CreateDIBSection(memDC, SIZE, -SIZE, arena);
        if (result == null) {
            log.error("Failed to create DIB section");
            GDI32.DeleteDC(memDC);
            arena.close();
            return;
        }

        bitmap = result.bitmap();
        pixels = result.pixels();

        // Select bitmap into DC
        GDI32.SelectObject(memDC, bitmap);

        // Draw the crosshair
        drawCrosshair();

        created = true;
        log.info("Debug cursor image created ({}x{} ARGB)", SIZE, SIZE);
    }

    /**
     * Draw the crosshair pattern into the pixel buffer.
     * Layout: red crosshair with black shadow, transparent background.
     */
    private void drawCrosshair() {
        // Clear to fully transparent
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                setPixel(x, y, TRANSPARENT);
            }
        }

        // Draw shadow (offset +1 pixel down and right)
        int shadowOffset = 1;
        int shadowCenter = HALF + shadowOffset;

        // Shadow horizontal line
        for (int x = 0; x < SIZE; x++) {
            for (int dy = -1; dy <= 1; dy++) {
                int y = shadowCenter + dy;
                if (y >= 0 && y < SIZE) {
                    setPixel(x, y, SHADOW_COLOR);
                }
            }
        }

        // Shadow vertical line
        for (int y = 0; y < SIZE; y++) {
            for (int dx = -1; dx <= 1; dx++) {
                int x = shadowCenter + dx;
                if (x >= 0 && x < SIZE) {
                    setPixel(x, y, SHADOW_COLOR);
                }
            }
        }

        // Draw red crosshair (3 pixels wide, centered)
        // Horizontal line at y=HALF (15,16,17 for 3px width)
        for (int x = 0; x < SIZE; x++) {
            for (int dy = -1; dy <= 1; dy++) {
                setPixel(x, HALF + dy, CROSSHAIR_COLOR);
            }
        }

        // Vertical line at x=HALF
        for (int y = 0; y < SIZE; y++) {
            for (int dx = -1; dx <= 1; dx++) {
                setPixel(HALF + dx, y, CROSSHAIR_COLOR);
            }
        }

        // Draw center dot (3x3 black square)
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                setPixel(HALF + dx, HALF + dy, CENTER_COLOR);
            }
        }
    }

    /**
     * Set a pixel in the DIB section.
     * For top-down DIB (negative height), row 0 is at the top.
     *
     * @param x     X coordinate (0 to SIZE-1)
     * @param y     Y coordinate (0 to SIZE-1)
     * @param bgra  Color in BGRA format packed as int
     */
    private void setPixel(int x, int y, int bgra) {
        if (x < 0 || x >= SIZE || y < 0 || y >= SIZE) return;

        // For top-down DIB, offset calculation is straightforward
        long offset = ((long) y * SIZE + x) * 4;
        pixels.set(ValueLayout.JAVA_INT, offset, bgra);
    }

    /**
     * Get the memory DC containing the bitmap.
     * Use this with UpdateLayeredWindow.
     */
    public MemorySegment getMemoryDC() {
        return memDC;
    }

    /**
     * Get the bitmap size.
     */
    public int getSize() {
        return SIZE;
    }

    /**
     * Check if the image has been created.
     */
    public boolean isCreated() {
        return created;
    }

    /**
     * Dispose of the bitmap and DC.
     * Call this on app close.
     */
    public void dispose() {
        if (!created) return;

        if (bitmap != null && bitmap.address() != 0) {
            GDI32.DeleteObject(bitmap);
        }
        if (memDC != null && memDC.address() != 0) {
            GDI32.DeleteDC(memDC);
        }
        if (arena != null) {
            arena.close();
        }

        created = false;
        log.info("Debug cursor image disposed");
    }
}
