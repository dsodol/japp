package com.sodol.japp.ui.d2d;

import com.sodol.infra.windows.D2D1;
import com.sodol.infra.windows.DWrite;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.IFontRefProvider;
import com.sodol.japp.ui.LogicalFontData;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.HashMap;
import java.util.Map;

/**
 * Direct2D-based drawing surface implementing IDrawingSurface.
 *
 * <p>Uses Direct2D for rendering and DirectWrite for text.
 * This class manages the render target lifecycle and provides
 * all drawing operations needed by IDrawingSurface.</p>
 */
public class D2D_DrawingSurface implements IDrawingSurface, IFontRefProvider {

    // D2D resources
    private MemorySegment pD2DFactory;
    private MemorySegment pRenderTarget;
    private MemorySegment pDWriteFactory;

    // Brushes (recreated on color change)
    private MemorySegment pBackgroundBrush;
    private MemorySegment pFillBrush;
    private MemorySegment pLineBrush;
    private MemorySegment pTextBrush;

    // Current colors (RGB floats)
    private float bgR, bgG, bgB;
    private float fillR, fillG, fillB;
    private float lineR, lineG, lineB;
    private float textR, textG, textB;

    // Fonts
    private final Map<LogicalFontData, D2D_FontRef> fontRegistry = new HashMap<>();
    private D2D_FontRef defaultFont;
    private D2D_FontRef currentFont;

    // Canvas dimensions (set by hosting control)
    private int canvasWidth;
    private int canvasHeight;
    private int physicalWidth;
    private int physicalHeight;
    private int scrollX;
    private int scrollY;

    // Arena for per-frame allocations
    private Arena frameArena;

    /**
     * Creates a D2D drawing surface.
     *
     * @param hwnd window handle for the render target
     * @param width initial width
     * @param height initial height
     * @param defaultFontData default font specification
     */
    public D2D_DrawingSurface(long hwnd, int width, int height, LogicalFontData defaultFontData) {
        this.physicalWidth = width;
        this.physicalHeight = height;
        this.canvasWidth = width;
        this.canvasHeight = height;

        // Default colors (white background, black everything else)
        bgR = bgG = bgB = 1.0f;
        fillR = fillG = fillB = 0.0f;
        lineR = lineG = lineB = 0.0f;
        textR = textG = textB = 0.0f;

        try (Arena initArena = Arena.ofConfined()) {
            // Create D2D factory
            pD2DFactory = D2D1.createFactory(Arena.global());
            if (pD2DFactory == null || pD2DFactory.equals(MemorySegment.NULL)) {
                throw new RuntimeException("Failed to create D2D factory");
            }

            // Create render target
            pRenderTarget = D2D1.createHwndRenderTarget(pD2DFactory, hwnd, width, height, Arena.global());
            if (pRenderTarget == null || pRenderTarget.equals(MemorySegment.NULL)) {
                throw new RuntimeException("Failed to create D2D render target");
            }

            // Create DirectWrite factory
            pDWriteFactory = DWrite.createFactory(Arena.global());
            if (pDWriteFactory == null || pDWriteFactory.equals(MemorySegment.NULL)) {
                throw new RuntimeException("Failed to create DirectWrite factory");
            }

            // Create default font
            defaultFont = createFontRef(defaultFontData);
            currentFont = defaultFont;

            // Create initial brushes
            createBrushes();
        }
    }

    private void createBrushes() {
        // Release old brushes
        releaseBrushes();

        // Create new brushes with current colors
        pBackgroundBrush = D2D1.createSolidColorBrush(pRenderTarget, bgR, bgG, bgB, 1.0f, Arena.global());
        pFillBrush = D2D1.createSolidColorBrush(pRenderTarget, fillR, fillG, fillB, 1.0f, Arena.global());
        pLineBrush = D2D1.createSolidColorBrush(pRenderTarget, lineR, lineG, lineB, 1.0f, Arena.global());
        pTextBrush = D2D1.createSolidColorBrush(pRenderTarget, textR, textG, textB, 1.0f, Arena.global());
    }

    private void releaseBrushes() {
        if (pBackgroundBrush != null) D2D1.release(pBackgroundBrush);
        if (pFillBrush != null) D2D1.release(pFillBrush);
        if (pLineBrush != null) D2D1.release(pLineBrush);
        if (pTextBrush != null) D2D1.release(pTextBrush);
        pBackgroundBrush = pFillBrush = pLineBrush = pTextBrush = null;
    }

    // ========================================================================
    // Render cycle
    // ========================================================================

    /**
     * Begins a drawing operation. Must be called before any draw methods.
     */
    public void beginDraw() {
        frameArena = Arena.ofConfined();
        D2D1.beginDraw(pRenderTarget);
    }

    /**
     * Ends a drawing operation and presents the result.
     *
     * @return true if successful, false if render target needs recreation
     */
    public boolean endDraw() {
        int hr = D2D1.endDraw(pRenderTarget);
        if (frameArena != null) {
            frameArena.close();
            frameArena = null;
        }
        return hr >= 0 && hr != D2D1.D2DERR_RECREATE_TARGET;
    }

    /**
     * Resizes the render target.
     */
    public void resize(int width, int height) {
        this.physicalWidth = width;
        this.physicalHeight = height;
        if (pRenderTarget != null) {
            try (Arena arena = Arena.ofConfined()) {
                D2D1.resize(pRenderTarget, width, height, arena);
            }
        }
    }

    // ========================================================================
    // Font management
    // ========================================================================

    private D2D_FontRef createFontRef(LogicalFontData fontData) {
        int fontWeight = fontData.isBold() ? DWrite.DWRITE_FONT_WEIGHT_BOLD : DWrite.DWRITE_FONT_WEIGHT_NORMAL;
        int fontStyle = fontData.isItalic() ? DWrite.DWRITE_FONT_STYLE_ITALIC : DWrite.DWRITE_FONT_STYLE_NORMAL;

        // Convert point size to DIPs to match GDI/SWT font sizing
        // GDI interprets FontData size as points and converts: pixels = points * DPI / 72
        // At 96 DPI: 14pt -> ~18.67 pixels. DirectWrite expects DIPs (= pixels at 96 DPI).
        float dipSize = fontData.getSize() * 96f / 72f;

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment pTextFormat = DWrite.createTextFormat(
                    pDWriteFactory,
                    fontData.getName(),
                    dipSize,
                    fontWeight,
                    fontStyle,
                    arena
            );

            if (pTextFormat == null || pTextFormat.equals(MemorySegment.NULL)) {
                throw new RuntimeException("Failed to create text format for " + fontData.getName());
            }

            // Disable word wrapping for single-line text
            DWrite.setWordWrapping(pTextFormat, DWrite.DWRITE_WORD_WRAPPING_NO_WRAP);

            return new D2D_FontRef(pDWriteFactory, pTextFormat, fontData, arena);
        }
    }

    @Override
    public IFontRef getOrCreateFontRef(LogicalFontData fontData) {
        return fontRegistry.computeIfAbsent(fontData, this::createFontRef);
    }

    @Override
    public IFontRef getOrCreateFontRef(String fontName, int height) {
        return getOrCreateFontRef(new LogicalFontData(fontName, height));
    }

    @Override
    public void setFont(IFontRef font) {
        this.currentFont = (D2D_FontRef) font;
    }

    @Override
    public IFontRef getDefaultFont() {
        return defaultFont;
    }

    // ========================================================================
    // Colors
    // ========================================================================

    @Override
    public void setBackgroundColor(int r, int g, int b) {
        bgR = r / 255.0f;
        bgG = g / 255.0f;
        bgB = b / 255.0f;
        if (pBackgroundBrush != null) {
            D2D1.release(pBackgroundBrush);
            pBackgroundBrush = D2D1.createSolidColorBrush(pRenderTarget, bgR, bgG, bgB, 1.0f, Arena.global());
        }
    }

    @Override
    public void setFillColor(int r, int g, int b) {
        fillR = r / 255.0f;
        fillG = g / 255.0f;
        fillB = b / 255.0f;
        if (pFillBrush != null) {
            D2D1.release(pFillBrush);
            pFillBrush = D2D1.createSolidColorBrush(pRenderTarget, fillR, fillG, fillB, 1.0f, Arena.global());
        }
    }

    @Override
    public void setLineColor(int r, int g, int b) {
        lineR = r / 255.0f;
        lineG = g / 255.0f;
        lineB = b / 255.0f;
        if (pLineBrush != null) {
            D2D1.release(pLineBrush);
            pLineBrush = D2D1.createSolidColorBrush(pRenderTarget, lineR, lineG, lineB, 1.0f, Arena.global());
        }
    }

    @Override
    public void setTextColor(int r, int g, int b) {
        textR = r / 255.0f;
        textG = g / 255.0f;
        textB = b / 255.0f;
        if (pTextBrush != null) {
            D2D1.release(pTextBrush);
            pTextBrush = D2D1.createSolidColorBrush(pRenderTarget, textR, textG, textB, 1.0f, Arena.global());
        }
    }

    @Override
    public void setTextColor(int colorRef) {
        // COLORREF is 0x00BBGGRR
        int r = colorRef & 0xFF;
        int g = (colorRef >> 8) & 0xFF;
        int b = (colorRef >> 16) & 0xFF;
        setTextColor(r, g, b);
    }

    // ========================================================================
    // Drawing operations
    // ========================================================================

    @Override
    public void fillBackground() {
        if (frameArena == null) return;
        D2D1.clear(pRenderTarget, bgR, bgG, bgB, 1.0f, frameArena);
    }

    @Override
    public void fillRect(int x, int y, int width, int height) {
        if (frameArena == null || pFillBrush == null) return;
        D2D1.fillRectangle(pRenderTarget, x, y, x + width, y + height, pFillBrush, frameArena);
    }

    @Override
    public void fillRect(int x, int y, int width, int height, int colorRef) {
        if (frameArena == null) return;
        int r = colorRef & 0xFF;
        int g = (colorRef >> 8) & 0xFF;
        int b = (colorRef >> 16) & 0xFF;
        MemorySegment brush = D2D1.createSolidColorBrush(pRenderTarget, r / 255.0f, g / 255.0f, b / 255.0f, 1.0f, frameArena);
        if (brush != null) {
            D2D1.fillRectangle(pRenderTarget, x, y, x + width, y + height, brush, frameArena);
            D2D1.release(brush);
        }
    }

    @Override
    public void drawLine(int x1, int y1, int x2, int y2) {
        if (frameArena == null || pLineBrush == null) return;
        D2D1.drawLine(pRenderTarget, x1, y1, x2, y2, pLineBrush, 1.0f, null, frameArena);
    }

    @Override
    public void drawLine(int x1, int y1, int x2, int y2, int colorRef) {
        if (frameArena == null) return;
        int r = colorRef & 0xFF;
        int g = (colorRef >> 8) & 0xFF;
        int b = (colorRef >> 16) & 0xFF;
        MemorySegment brush = D2D1.createSolidColorBrush(pRenderTarget, r / 255.0f, g / 255.0f, b / 255.0f, 1.0f, frameArena);
        if (brush != null) {
            D2D1.drawLine(pRenderTarget, x1, y1, x2, y2, brush, 1.0f, null, frameArena);
            D2D1.release(brush);
        }
    }

    @Override
    public void drawChar(int x, int y, char c) {
        drawText(x, y, String.valueOf(c));
    }

    @Override
    public void drawChar(int x, int y, char c, int colorRef) {
        drawText(x, y, String.valueOf(c), colorRef);
    }

    @Override
    public void drawText(int x, int y, String s) {
        if (frameArena == null || pTextBrush == null || currentFont == null || s == null || s.isEmpty()) return;
        D2D1.drawText(pRenderTarget, s, currentFont.getTextFormat(),
                x, y, x + 100000, y + currentFont.getHeight(),
                pTextBrush, frameArena);
    }

    @Override
    public void drawText(int x, int y, String s, int colorRef) {
        if (frameArena == null || currentFont == null || s == null || s.isEmpty()) return;
        int r = colorRef & 0xFF;
        int g = (colorRef >> 8) & 0xFF;
        int b = (colorRef >> 16) & 0xFF;
        MemorySegment brush = D2D1.createSolidColorBrush(pRenderTarget, r / 255.0f, g / 255.0f, b / 255.0f, 1.0f, frameArena);
        if (brush != null) {
            D2D1.drawText(pRenderTarget, s, currentFont.getTextFormat(),
                    x, y, x + 100000, y + currentFont.getHeight(),
                    brush, frameArena);
            D2D1.release(brush);
        }
    }

    // ========================================================================
    // Text measurement
    // ========================================================================

    @Override
    public int getTextWidth(String s) {
        if (s == null || s.isEmpty() || currentFont == null) return 0;

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment layout = DWrite.createTextLayout(
                    pDWriteFactory, s, currentFont.getTextFormat(), 100000f, 1000f, arena);
            if (layout == null || layout.equals(MemorySegment.NULL)) return 0;

            MemorySegment metrics = DWrite.getMetrics(layout, arena);
            int width = 0;
            if (metrics != null && !metrics.equals(MemorySegment.NULL)) {
                width = Math.round(DWrite.getMetricsWidth(metrics));
            }
            DWrite.release(layout);
            return width;
        }
    }

    @Override
    public int getCharWidth(char c) {
        return getTextWidth(String.valueOf(c));
    }

    @Override
    public int getTextHeight() {
        return currentFont != null ? currentFont.getHeight() : 16;
    }

    // ========================================================================
    // Canvas dimensions
    // ========================================================================

    @Override
    public int getCanvasWidth() {
        return canvasWidth;
    }

    @Override
    public int getCanvasHeight() {
        return canvasHeight;
    }

    @Override
    public int getPhysicalWidth() {
        return physicalWidth;
    }

    @Override
    public int getPhysicalHeight() {
        return physicalHeight;
    }

    @Override
    public int getScrollX() {
        return scrollX;
    }

    @Override
    public int getScrollY() {
        return scrollY;
    }

    /**
     * Sets the canvas (virtual) dimensions.
     */
    public void setCanvasSize(int width, int height) {
        this.canvasWidth = width;
        this.canvasHeight = height;
    }

    /**
     * Sets the scroll offset.
     */
    public void setScroll(int x, int y) {
        this.scrollX = x;
        this.scrollY = y;
    }

    // ========================================================================
    // Resource management
    // ========================================================================

    @Override
    public void dispose() {
        releaseBrushes();

        for (D2D_FontRef fontRef : fontRegistry.values()) {
            fontRef.dispose();
        }
        fontRegistry.clear();

        if (defaultFont != null) {
            defaultFont.dispose();
            defaultFont = null;
        }

        if (pRenderTarget != null) {
            D2D1.release(pRenderTarget);
            pRenderTarget = null;
        }

        if (pDWriteFactory != null) {
            DWrite.release(pDWriteFactory);
            pDWriteFactory = null;
        }

        if (pD2DFactory != null) {
            D2D1.release(pD2DFactory);
            pD2DFactory = null;
        }
    }

    /**
     * Gets the render target pointer (for advanced usage).
     */
    public MemorySegment getRenderTarget() {
        return pRenderTarget;
    }

    /**
     * Gets the DirectWrite factory pointer (for advanced usage).
     */
    public MemorySegment getDWriteFactory() {
        return pDWriteFactory;
    }
}
