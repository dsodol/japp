package com.sodol.japp.ui;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;

/**
 * SWT Canvas with WinAPI-based drawing.
 *
 * <p>Provides convenient methods for direct GDI32 drawing without
 * requiring clients to know FFM or WinAPI details.</p>
 *
 * <h2>Usage</h2>
 * <pre>
 * public class MyCanvas extends DS_Canvas {
 *     public MyCanvas(Composite parent, int style, FontData defaultFont) {
 *         super(parent, style, defaultFont);
 *     }
 *
 *     protected void paint() {
 *         super.paint();  // fills background
 *
 *         // State-based drawing
 *         setFillColor(255, 0, 0);
 *         fillRect(10, 10, 100, 50);
 *
 *         // Explicit color drawing
 *         fillRect(120, 10, 100, 50, GDI32.RGB(0, 255, 0));
 *
 *         // Text
 *         drawText(10, 70, "Hello World");
 *     }
 * }
 * </pre>
 */
public class DS_Canvas extends Canvas implements IDrawingSurface, IFontRefProvider {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // =========================================================================
    // Font Registry
    // =========================================================================

    public static FontData fontDataFromLogicalFontData(LogicalFontData logicalFontData) {
        FontData fontData = new FontData(logicalFontData.getName(), logicalFontData.getSize(), 0);
        if (logicalFontData.isBold) {
            fontData.setStyle(fontData.getStyle() | SWT.BOLD);
        }
        if (logicalFontData.isItalic) {
            fontData.setStyle(fontData.getStyle() | SWT.ITALIC);
        }
        return fontData;
    }

    public static LogicalFontData logicalFontDataFromFontData(FontData fd) {
        LogicalFontData logicalFontData = new LogicalFontData(fd.getName(), fd.getHeight());
        if ((fd.getStyle() & SWT.BOLD) == 1) {
            logicalFontData.setBold(true);
        }
        if ((fd.getStyle() & SWT.ITALIC) == 1) {
            logicalFontData.setBold(true);
        }
        return logicalFontData;
    }

    /**
     * Handle to a registered font.
     */
    public class FontRef implements IFontRef {
        private final Font font;
        private final GDI32.TextMetrics metrics;

        protected LogicalFontData logicalFontData;
        protected FontData fontData;

        // Measurement resources (owned by this FontRef)
        private final GC measurementGC;
        private final MemorySegment hdcSeg;
        private final Arena arena;
        private final MemorySegment twoCharBuffer;
        private final MemorySegment dxArray;
        private final MemorySegment gcpResults;

        private FontRef(LogicalFontData logicalFontData) {
            this.logicalFontData = logicalFontData;
            this.fontData = fontDataFromLogicalFontData(logicalFontData);
            this.font = new Font(getDisplay(), fontData);
            this.metrics = getTextMetrics(font);

            // Initialize measurement resources
            this.measurementGC = new GC(DS_Canvas.this);
            this.measurementGC.setFont(font);
            long hdc = measurementGC.prepareAndGetHandle(true);
            this.hdcSeg = MemorySegment.ofAddress(hdc);

            this.arena = Arena.ofAuto();
            this.twoCharBuffer = arena.allocate(ValueLayout.JAVA_CHAR, 2);
            this.dxArray = arena.allocate(ValueLayout.JAVA_INT, 2);
            this.gcpResults = arena.allocate(GDI32.GCP_RESULTSW);
        }

        public Font getFont() {
            return font;
        }

        public GDI32.TextMetrics getMetrics() {
            return metrics;
        }

        public DS_Canvas getCanvas() {
            return DS_Canvas.this;
        }

        @Override
        public int getAscent() {
            return metrics.ascent();
        }

        @Override
        public int getDescent() {
            return metrics.descent();
        }

        @Override
        public int getLineGap() {
            return metrics.internalLeading();
        }

        @Override
        public int getCharacterBodyHeight() {
            return metrics.height() - metrics.internalLeading();
        }

        @Override
        public int getCellHeight() {
            return metrics.height();
        }

        @Override
        public int[] getCharacterPositions(String text) {
            return getCanvas().getCharacterPositions(text, this);
        }

        @Override
        public int getCharPairWidth(char first, char second) {
            twoCharBuffer.setAtIndex(ValueLayout.JAVA_CHAR, 0, first);
            twoCharBuffer.setAtIndex(ValueLayout.JAVA_CHAR, 1, second);
            return GDI32.GetCharPairWidth(hdcSeg, twoCharBuffer, dxArray, gcpResults);
        }

        @Override
        public String getName() {
            return fontData.getName();
        }

        @Override
        public boolean isBold() {
            return metrics.isBold();
        }

        @Override
        public boolean isItalic() {
            return metrics.italic();
        }
    }

    private final Map<LogicalFontData, FontRef> fontIndex = new HashMap<>();
    private FontRef defaultFontRef;
    private FontRef currentFontRef;

    // =========================================================================
    // Color State
    // =========================================================================

    protected int backgroundColor = GDI32.RGB(255, 255, 255);  // white
    protected int fillColor = GDI32.RGB(255, 255, 255);        // white
    protected int lineColor = GDI32.RGB(0, 0, 0);              // black
    protected int textColor = GDI32.RGB(0, 0, 0);              // black

    // =========================================================================
    // Physical Dimensions
    // =========================================================================

    protected int physicalWidth;
    protected int physicalHeight;

    // =========================================================================
    // Paint State (valid only during paint cycle)
    // =========================================================================

    protected MemorySegment currentHdc;
    protected GC currentGC;

    // =========================================================================
    // FFM Resources
    // =========================================================================

    protected final Arena arena;
    protected final MemorySegment charBuffer;

    // =========================================================================
    // Constructor
    // =========================================================================

    /**
     * Create a DS_Canvas with a default font.
     *
     * @param parent      Parent composite
     * @param style       SWT style flags
     * @param defaultFont Font to use by default (required)
     */
    public DS_Canvas(Composite parent, int style, LogicalFontData logicalFontDataDefault) {
        super(parent, style | SWT.DOUBLE_BUFFERED);

        // Allocate FFM resources once
        arena = Arena.ofAuto();
        charBuffer = arena.allocate(ValueLayout.JAVA_CHAR);

        // Register default font
        defaultFontRef = registerFont(logicalFontDataDefault);
        currentFontRef = defaultFontRef;

        addListener(SWT.Paint, e -> {
            currentGC = e.gc;
            currentGC.setFont(currentFontRef.getFont());
            long hdc = currentGC.prepareAndGetHandle(true);
            currentHdc = MemorySegment.ofAddress(hdc);
            //updatePhysicalDimensions();
            paint();
            currentHdc = null;
            currentGC = null;
        });

        addListener(SWT.Resize, e -> updatePhysicalDimensions());

        log.trace("DS_Canvas created with font: {}", logicalFontDataDefault);
    }

    // =========================================================================
    // Font Management
    // =========================================================================

    /**
     * Register a font for use. If the same FontData was already registered,
     * returns the existing FontRef (getOrCreate semantics).
     *
     * @param fd Font data describing the font
     */
    public FontRef registerFont(LogicalFontData fd) {
        return fontIndex.computeIfAbsent(fd, FontRef::new);
    }

    /**
     * Set the current font for text drawing.
     */
    @Override
    public void setFont(IFontRef fontRef) {
        this.currentFontRef = (FontRef) fontRef;
        if (currentGC != null) {
            currentGC.setFont(currentFontRef.getFont());
        }
    }

    /**
     * Get the default font reference.
     */
    @Override
    public FontRef getDefaultFont() {
        return defaultFontRef;
    }

    // =========================================================================
    // Color Setters (state-based)
    // =========================================================================

    /**
     * Set background color. Drawn automatically by {@link #paint()}.
     * Call {@link #redraw()} explicitly if you need the change to be visible immediately.
     */
    @Override
    public void setBackgroundColor(int r, int g, int b) {
        this.backgroundColor = GDI32.RGB(r, g, b);
    }

    /**
     * Set fill color for subsequent {@link #fillRect(int, int, int, int)} calls.
     */
    @Override
    public void setFillColor(int r, int g, int b) {
        this.fillColor = GDI32.RGB(r, g, b);
    }

    /**
     * Set line color for subsequent {@link #drawLine(int, int, int, int)} calls.
     */
    @Override
    public void setLineColor(int r, int g, int b) {
        this.lineColor = GDI32.RGB(r, g, b);
    }

    /**
     * Set text color for subsequent {@link #drawText(int, int, String)} calls.
     */
    @Override
    public void setTextColor(int r, int g, int b) {
        this.textColor = GDI32.RGB(r, g, b);
    }

    /**
     * Set text color using COLORREF value.
     */
    @Override
    public void setTextColor(int colorRef) {
        this.textColor = colorRef;
    }

    // =========================================================================
    // Paint
    // =========================================================================

    /**
     * Override to draw content. Default fills canvas with background color.
     * Call super.paint() first, then draw your content.
     */
    public void paint() {
        fillBackground();
    }

    @Override
    public void fillBackground() {
        if (currentHdc == null) return;

        MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
        GDI32.SelectObject(currentHdc, dcBrush);
        GDI32.SetDCBrushColor(currentHdc, backgroundColor);

        MemorySegment nullPen = GDI32.GetStockObject(GDI32.NULL_PEN);
        GDI32.SelectObject(currentHdc, nullPen);

        GDI32.Rectangle(currentHdc, 0, 0, physicalWidth + 1, physicalHeight + 1);
    }

    // =========================================================================
    // Fill Rectangle
    // =========================================================================

    private void fillRectImpl(int x, int y, int width, int height, int colorRef) {
        if (currentHdc == null) return;

        MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
        GDI32.SelectObject(currentHdc, dcBrush);
        GDI32.SetDCBrushColor(currentHdc, colorRef);

        MemorySegment nullPen = GDI32.GetStockObject(GDI32.NULL_PEN);
        GDI32.SelectObject(currentHdc, nullPen);

        // +1 because GDI32.Rectangle excludes right/bottom edge
        GDI32.Rectangle(currentHdc, x, y, x + width + 1, y + height + 1);
    }

    /**
     * Fill a rectangle using current fill color.
     */
    @Override
    public void fillRect(int x, int y, int width, int height) {
        fillRectImpl(x, y, width, height, fillColor);
    }

    /**
     * Fill a rectangle with explicit color.
     *
     * @param colorRef Color in COLORREF format (use {@link GDI32#RGB(int, int, int)})
     */
    @Override
    public void fillRect(int x, int y, int width, int height, int colorRef) {
        fillRectImpl(x, y, width, height, colorRef);
    }

    // =========================================================================
    // Draw Line
    // =========================================================================

    /**
     * Draw a line using current line color.
     */
    @Override
    public void drawLine(int x1, int y1, int x2, int y2) {
        drawLineImpl(x1, y1, x2, y2, lineColor);
    }

    /**
     * Draw a line with explicit color.
     *
     * @param colorRef Color in COLORREF format (use {@link GDI32#RGB(int, int, int)})
     */
    @Override
    public void drawLine(int x1, int y1, int x2, int y2, int colorRef) {
        drawLineImpl(x1, y1, x2, y2, colorRef);
    }

    private void drawLineImpl(int x1, int y1, int x2, int y2, int colorRef) {
        if (currentHdc == null) return;

        MemorySegment dcPen = GDI32.GetStockObject(GDI32.DC_PEN);
        GDI32.SelectObject(currentHdc, dcPen);
        GDI32.SetDCPenColor(currentHdc, colorRef);

        GDI32.MoveToEx(currentHdc, x1, y1);
        GDI32.LineTo(currentHdc, x2, y2);
    }
    // =========================================================================
    // Draw Text
    // =========================================================================

    /**
     * Draw a single character using current font and text color.
     */
    @Override
    public void drawChar(int x, int y, char c) {
        drawCharImpl(x, y, c, textColor);
    }

    /**
     * Draw a single character with explicit color.
     */
    @Override
    public void drawChar(int x, int y, char c, int colorRef) {
        drawCharImpl(x, y, c, colorRef);
    }

    private void drawCharImpl(int x, int y, char c, int colorRef) {
        if (currentHdc == null || currentGC == null) return;

        // Sync font to GC and get fresh HDC
        currentGC.setFont(currentFontRef.getFont());
        long hdc = currentGC.prepareAndGetHandle(true);
        currentHdc = MemorySegment.ofAddress(hdc);

        GDI32.SetTextColor(currentHdc, colorRef);
        charBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
        GDI32.ExtTextOutW(currentHdc, x, y, charBuffer, 1);
    }

    /**
     * Draw a string using current font and text color.
     */
    @Override
    public void drawText(int x, int y, String s) {
        drawTextImpl(x, y, s, textColor);
    }

    /**
     * Draw a string with explicit color.
     */
    @Override
    public void drawText(int x, int y, String s, int colorRef) {
        drawTextImpl(x, y, s, colorRef);
    }

    private void drawTextImpl(int x, int y, String s, int colorRef) {
        if (currentHdc == null || currentGC == null || s == null || s.isEmpty()) return;

        // Sync font to GC and get fresh HDC
        currentGC.setFont(currentFontRef.getFont());
        long hdc = currentGC.prepareAndGetHandle(true);
        currentHdc = MemorySegment.ofAddress(hdc);

        // Set text color
        GDI32.SetTextColor(currentHdc, colorRef);

        // Allocate per-call, draw whole string (like SWT does)
        char[] chars = s.toCharArray();
        try (Arena tempArena = Arena.ofConfined()) {
            MemorySegment strBuf = tempArena.allocate(ValueLayout.JAVA_CHAR, chars.length);
            for (int i = 0; i < chars.length; i++) {
                strBuf.setAtIndex(ValueLayout.JAVA_CHAR, i, chars[i]);
            }
            GDI32.ExtTextOutW(currentHdc, x, y, strBuf, chars.length);
        }
    }
    // =========================================================================
    // Text Measurement
    // =========================================================================

    /**
     * Get the width of a string in pixels using current font.
     * Can be called outside paint() cycle.
     */
    @Override
    public int getTextWidth(String s) {
        if (s == null || s.isEmpty()) return 0;

        GC gc = new GC(this);
        gc.setFont(currentFontRef.getFont());

        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        int width = 0;
        try (Arena tempArena = Arena.ofConfined()) {
            char[] chars = s.toCharArray();
            MemorySegment strBuf = tempArena.allocate(ValueLayout.JAVA_CHAR, chars.length);
            for (int i = 0; i < chars.length; i++) {
                strBuf.setAtIndex(ValueLayout.JAVA_CHAR, i, chars[i]);
            }
            GDI32.TextExtent ext = GDI32.GetTextExtentPoint32W(hdcSeg, strBuf, chars.length, tempArena);
            if (ext != null) {
                width = ext.cx();
            }
        }

        gc.dispose();
        return width;
    }

    /**
     * Get the width of a single character in pixels using current font.
     * Can be called outside paint() cycle.
     */
    @Override
    public int getCharWidth(char c) {
        GC gc = new GC(this);
        gc.setFont(currentFontRef.getFont());

        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        int width = 0;
        try (Arena tempArena = Arena.ofConfined()) {
            charBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
            GDI32.TextExtent ext = GDI32.GetTextExtentPoint32W(hdcSeg, charBuffer, 1, tempArena);
            if (ext != null) {
                width = ext.cx();
            }
        }

        gc.dispose();
        return width;
    }

    /**
     * Get the height of text in pixels using current font.
     * Can be called outside paint() cycle.
     */
    @Override
    public int getTextHeight() {
        return getTextHeight(currentFontRef);
    }

    /**
     * Get the height of text in pixels using specified font.
     * Can be called outside paint() cycle.
     */
    public int getTextHeight(FontRef font) {
        GC gc = new GC(this);
        gc.setFont(font.getFont());

        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        int height = 16;  // fallback
        try (Arena tempArena = Arena.ofConfined()) {
            MemorySegment buf = tempArena.allocate(ValueLayout.JAVA_CHAR);
            buf.set(ValueLayout.JAVA_CHAR, 0, 'M');
            GDI32.TextExtent ext = GDI32.GetTextExtentPoint32W(hdcSeg, buf, 1, tempArena);
            if (ext != null) {
                height = ext.cy();
            }
        }

        gc.dispose();
        return height;
    }

    /**
     * Get full font metrics (ascent, descent, leading) using specified font.
     * Can be called outside paint() cycle.
     */
    public GDI32.TextMetrics getTextMetrics(Font font) {
        GC gc = new GC(this);
        gc.setFont(font);

        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        GDI32.TextMetrics metrics;
        try (Arena tempArena = Arena.ofConfined()) {
            metrics = GDI32.GetTextMetricsW(hdcSeg, tempArena);
        }

        gc.dispose();
        return metrics != null ? metrics : new GDI32.TextMetrics(
                16, 13, 3, 0, 0, 8, 16,  // height, ascent, descent, internalLeading, externalLeading, aveCharWidth, maxCharWidth
                400, 0, 96, 96,          // weight, overhang, digitizedAspectX, digitizedAspectY
                ' ', '~', '?', ' ',      // firstChar, lastChar, defaultChar, breakChar
                false, false, false,     // italic, underlined, struckOut
                0, 0                     // pitchAndFamily (0 = monospace), charSet
        );
    }

    /**
     * Get full font metrics using specified FontRef.
     */
    public GDI32.TextMetrics getTextMetrics(FontRef fontRef) {
        return getTextMetrics(fontRef.getFont());
    }

    /**
     * Get advance width of each character with kerning applied.
     * Uses GetCharacterPlacementW with GCP_USEKERNING flag.
     * Can be called outside paint() cycle.
     *
     * @param text The text to measure
     * @param font The font to use for measurement
     * @return Array where result[i] = advance width of character i
     */
    public int[] getCharacterPositions(String text, FontRef font) {
        if (text == null || text.isEmpty()) {
            return new int[0];
        }

        GC gc = new GC(this);
        gc.setFont(font.getFont());

        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        int[] positions;
        try (Arena tempArena = Arena.ofConfined()) {
            positions = GDI32.GetCharacterPlacementW(hdcSeg, text, tempArena);
        }

        gc.dispose();
        return positions != null ? positions : new int[0];
    }

    // =========================================================================
    // Dimensions
    // =========================================================================

    /**
     * Get canvas width in pixels.
     */
    @Override
    public int getCanvasWidth() {
        return physicalWidth;
    }

    /**
     * Get canvas height in pixels.
     */
    @Override
    public int getCanvasHeight() {
        return physicalHeight;
    }

    protected void updatePhysicalDimensions() {
        int[] rect = User32.GetClientRect(handle);
        if (rect != null) {
            physicalWidth = rect[2];
            physicalHeight = rect[3];
        }
    }

    // =========================================================================
    // Dispose
    // =========================================================================

    @Override
    public void dispose() {
        for (FontRef ref : fontIndex.values()) {
            if (ref.measurementGC != null && !ref.measurementGC.isDisposed()) {
                ref.measurementGC.dispose();
            }
            Font font = ref.getFont();
            if (font != null && !font.isDisposed()) {
                font.dispose();
            }
        }
        fontIndex.clear();
        super.dispose();
    }

    @Override
    public int getPhysicalHeight() {
        return physicalHeight;
    }

    @Override
    public int getPhysicalWidth() {
        return physicalWidth;
    }

    @Override
    public IFontRef getOrCreateFontRef(String fontName, int height) {
        return registerFont(new LogicalFontData(fontName, height));
    }

    @Override
    public IFontRef getOrCreateFontRef(LogicalFontData logicalFontData) {
        return registerFont(logicalFontData);
    }

    @Override
    public int getScrollX() {
        return this.getHorizontalBar().getSelection();
    }

    @Override
    public int getScrollY() {
        return this.getVerticalBar().getSelection();
    }

    // =========================================================================
    // Backend API (for compatibility with DS_Canvas2)
    // =========================================================================

    /**
     * Backend type enum. DS_Canvas only supports GDI.
     */
    public enum Backend {GDI, D2D}

    /**
     * Set backend. This method does nothing on DS_Canvas (GDI-only).
     * Provided for API compatibility with DS_Canvas2.
     */
    public void setBackend(Backend backend) {
        // DS_Canvas is GDI-only, this method does nothing
    }

    /**
     * Get current backend. Always returns GDI for DS_Canvas.
     */
    public Backend getBackend() {
        return Backend.GDI;
    }
}
