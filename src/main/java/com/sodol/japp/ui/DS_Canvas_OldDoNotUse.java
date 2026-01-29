package com.sodol.japp.ui;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import org.eclipse.swt.SWT;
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
public class DS_Canvas_OldDoNotUse extends Canvas implements IDrawingSurface {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Create a DS_Canvas with a default font. Size in LogicalFontData is raw pixels.
     *
     * @param parent                 Parent composite
     * @param style                  SWT style flags
     * @param logicalFontDataDefault Font to use by default (required)
     */
    public DS_Canvas_OldDoNotUse(Composite parent, int style, LogicalFontData logicalFontDataDefault) {
        this(parent, style, logicalFontDataDefault, 1.0, 1.0);
    }

    /**
     * Create a DS_Canvas with DPI scaling. Size in LogicalFontData is in points,
     * converted to pixels using: {@code pixelHeight = pointSize * 96 * dpiScaleY / 72}.
     *
     * @param parent                 Parent composite
     * @param style                  SWT style flags
     * @param logicalFontDataDefault Font to use by default (required)
     * @param dpiScaleX              Horizontal DPI scale factor (1.0 = 96 DPI)
     * @param dpiScaleY              Vertical DPI scale factor (1.0 = 96 DPI)
     */
    public DS_Canvas_OldDoNotUse(Composite parent, int style, LogicalFontData logicalFontDataDefault,
                                 double dpiScaleX, double dpiScaleY) {
        super(parent, style | SWT.DOUBLE_BUFFERED);

        this.dpiScaleX = dpiScaleX;
        this.dpiScaleY = dpiScaleY;
        this.dpiAware = dpiScaleX != 1.0 || dpiScaleY != 1.0;

        // Allocate FFM resources once
        arena = Arena.ofAuto();
        charBuffer = arena.allocate(ValueLayout.JAVA_CHAR);

        addListener(SWT.Paint, e -> {
            currentGC = e.gc;
            long hdc = currentGC.prepareAndGetHandle(true);
            currentHdc = MemorySegment.ofAddress(hdc);
            paint();
            currentHdc = null;
            currentGC = null;
        });

        addListener(SWT.Resize, e -> updatePhysicalDimensions());

        log.trace("DS_Canvas created with font: {}, dpiScale: {}x{}", logicalFontDataDefault, dpiScaleX, dpiScaleY);
    }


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

    // =========================================================================
    // Font Registry
    // =========================================================================


    /**
     * Handle to a registered font. Direct Win32 HFONT, no SWT.
     */
    public class FontRef implements IFontRef {
        private final LogicalFontData logicalFontData;
        private final MemorySegment hFont;
        private final GDI32.TextMetrics metrics;

        // Cached metrics (all in pixels)
        private final int ascent;
        private final int descent;
        private final int lineGap;
        private final int characterBodyHeight;
        private final int cellHeight;

        // Measurement resources (owned by this FontRef)
        private final MemorySegment measurementHdc;
        private final MemorySegment previousFont;
        private final Arena arena;
        private final MemorySegment twoCharBuffer;
        private final MemorySegment dxArray;
        private final MemorySegment gcpResults;
        private final HashMap<Integer, Integer> charPairWidthCache = new HashMap<>();

        private FontRef(LogicalFontData logicalFontData) {
            this.logicalFontData = logicalFontData;
            this.arena = Arena.ofAuto();

            // Calculate pixel height from logical size
            int pixelHeight;
            if (dpiAware) {
                // Size is in points, convert: points * 96 DPI * scale / 72 points-per-inch
                pixelHeight = (int) (logicalFontData.getSize() * 96.0 * dpiScaleY / 72.0);
            } else {
                // Size is raw pixels
                pixelHeight = logicalFontData.getSize();
            }

            // Create font with negative height (character body height = em height)
            int weight = logicalFontData.isBold() ? GDI32.FW_BOLD : GDI32.FW_NORMAL;
            this.hFont = GDI32.CreateFontW(
                    -pixelHeight,
                    logicalFontData.getName(),
                    weight,
                    logicalFontData.isItalic(),
                    arena
            );

            // Create measurement DC and select font
            this.measurementHdc = GDI32.CreateCompatibleDC();
            this.previousFont = GDI32.SelectObject(measurementHdc, hFont);
            GDI32.SetBkMode(measurementHdc, GDI32.TRANSPARENT);

            // Get metrics
            this.metrics = GDI32.GetTextMetricsW(measurementHdc, arena);

            // Cache metrics
            this.ascent = metrics.ascent();
            this.descent = metrics.descent();
            this.lineGap = metrics.internalLeading();
            this.cellHeight = metrics.height();
            this.characterBodyHeight = cellHeight - lineGap;

            // Initialize character measurement resources
            this.twoCharBuffer = arena.allocate(ValueLayout.JAVA_CHAR, 2);
            this.dxArray = arena.allocate(ValueLayout.JAVA_INT, 2);
            this.gcpResults = arena.allocate(GDI32.GCP_RESULTSW);
        }

        public MemorySegment getHFont() {
            return hFont;
        }

        public GDI32.TextMetrics getMetrics() {
            return metrics;
        }

        public DS_Canvas_OldDoNotUse getCanvas() {
            return DS_Canvas_OldDoNotUse.this;
        }

        @Override
        public int getAscent() {
            return ascent;
        }

        @Override
        public int getDescent() {
            return descent;
        }

        @Override
        public int getLineGap() {
            return lineGap;
        }

        @Override
        public int getCharacterBodyHeight() {
            return characterBodyHeight;
        }

        @Override
        public int getCellHeight() {
            return cellHeight;
        }

        @Override
        public int[] getCharacterPositions(String text) {
            if (text == null || text.isEmpty()) {
                return new int[0];
            }
            return GDI32.GetCharacterPlacementW(measurementHdc, text, arena);
        }

        @Override
        public int getCharPairWidth(char first, char second) {
            int key = (first << 16) | second;
            Integer cached = charPairWidthCache.get(key);
            if (cached != null) return cached;

            twoCharBuffer.setAtIndex(ValueLayout.JAVA_CHAR, 0, first);
            twoCharBuffer.setAtIndex(ValueLayout.JAVA_CHAR, 1, second);
            int width = GDI32.GetCharPairWidth(measurementHdc, twoCharBuffer, dxArray, gcpResults);
            charPairWidthCache.put(key, width);
            return width;
        }

        @Override
        public String getName() {
            return logicalFontData.getName();
        }

        @Override
        public boolean isBold() {
            return metrics.isBold();
        }

        @Override
        public boolean isItalic() {
            return metrics.italic();
        }

        @Override
        public int getColor() {
            return logicalFontData.getColor();
        }

        @Override
        public int getTextWidth(String s) {
            if (s == null || s.isEmpty()) return 0;
            char[] chars = s.toCharArray();
            MemorySegment strBuf = arena.allocate(ValueLayout.JAVA_CHAR, chars.length);
            for (int i = 0; i < chars.length; i++) {
                strBuf.setAtIndex(ValueLayout.JAVA_CHAR, i, chars[i]);
            }
            GDI32.TextExtent ext = GDI32.GetTextExtentPoint32W(measurementHdc, strBuf, chars.length, arena);
            return ext != null ? ext.cx() : 0;
        }

        void dispose() {
            if (measurementHdc != null && measurementHdc.address() != 0) {
                GDI32.SelectObject(measurementHdc, previousFont);
                GDI32.DeleteDC(measurementHdc);
            }
            if (hFont != null && hFont.address() != 0) {
                GDI32.DeleteObject(hFont);
            }
        }

        @Override
        public LogicalFontData getTargetLogicalFontData() {
            return logicalFontData;
        }
    } // FontRef

    private final Map<LogicalFontData, FontRef> fontIndex = new HashMap<>();

    // =========================================================================
    // DPI Scaling
    // =========================================================================

    protected final double dpiScaleX;
    protected final double dpiScaleY;
    protected final boolean dpiAware;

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

    // =========================================================================
    // Paint
    // =========================================================================

    /**
     * Override to draw content. Default fills canvas with background color.
     * Call super.paint() first, then draw your content.
     */
    public void paint() {
        fillBackground(GDI32.RGB(255, 255, 255));
    }

    @Override
    public void fillBackground(int colorRef) {
        if (currentHdc == null) return;

        MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
        GDI32.SelectObject(currentHdc, dcBrush);
        GDI32.SetDCBrushColor(currentHdc, colorRef);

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
    // Draw Rectangle (outline only)
    // =========================================================================

    private void drawRectImpl(int x, int y, int width, int height, int lineWidth, int colorRef) {
        if (currentHdc == null) return;

        MemorySegment pen = GDI32.CreatePen(GDI32.PS_SOLID, lineWidth, colorRef);
        MemorySegment previousPen = GDI32.SelectObject(currentHdc, pen);

        MemorySegment nullBrush = GDI32.GetStockObject(GDI32.NULL_BRUSH);
        GDI32.SelectObject(currentHdc, nullBrush);

        // +1 because GDI32.Rectangle excludes right/bottom edge
        GDI32.Rectangle(currentHdc, x, y, x + width + 1, y + height + 1);

        GDI32.SelectObject(currentHdc, previousPen);
        GDI32.DeleteObject(pen);
    }

    /**
     * Draw a rectangle outline with explicit color and line width.
     *
     * @param lineWidth Line width in pixels
     * @param colorRef  Color in COLORREF format (use {@link GDI32#RGB(int, int, int)})
     */
    @Override
    public void drawRect(int x, int y, int width, int height, int lineWidth, int colorRef) {
        drawRectImpl(x, y, width, height, lineWidth, colorRef);
    }

    /**
     * Get full font metrics using specified FontRef.
     */
    public GDI32.TextMetrics getTextMetrics(FontRef fontRef) {
        return fontRef.getMetrics();
    }

    // =========================================================================
    // Dimensions
    // =========================================================================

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
            ref.dispose();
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

    @Override
    public void drawChar(int x, int y, char c, int colorRef, IFontRef fontRef) {
        if (currentHdc == null) return;

        GDI32.SelectObject(currentHdc, ((FontRef) fontRef).getHFont());
        GDI32.SetTextColor(currentHdc, colorRef);
        charBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
        GDI32.ExtTextOutW(currentHdc, x, y, charBuffer, 1);
    }

    @Override
    public void drawText(int x, int y, String s, int colorRef, IFontRef fontRef) {
        if (currentHdc == null || s == null || s.isEmpty()) return;

        GDI32.SelectObject(currentHdc, ((FontRef) fontRef).getHFont());
        GDI32.SetTextColor(currentHdc, colorRef);

        char[] chars = s.toCharArray();
        MemorySegment strBuf = arena.allocate(ValueLayout.JAVA_CHAR, chars.length);
        for (int i = 0; i < chars.length; i++) {
            strBuf.setAtIndex(ValueLayout.JAVA_CHAR, i, chars[i]);
        }
        GDI32.ExtTextOutW(currentHdc, x, y, strBuf, chars.length);
    }
}
