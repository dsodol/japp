package com.sodol.japp.ui;

import com.sodol.infra.windows.GDI32;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;

public class GdiDrawingSurface implements IDrawingSurface {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    int scrollX;
    int scrollY;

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

    // =========================================================================
    // FFM Resources
    // =========================================================================

    protected final Arena arena;
    protected final MemorySegment charBuffer;

    // All methods must use Win API directly. We only work with physical pixels here.
    // dpiScaleX and dpiScaleY are FOR FONTS ONLY.
    public GdiDrawingSurface(double dpiScaleX, double dpiScaleY) {

        this.dpiScaleX = dpiScaleX;
        this.dpiScaleY = dpiScaleY;
        this.dpiAware = dpiScaleX != 1.0 || dpiScaleY != 1.0;

        // Allocate FFM resources once
        arena = Arena.ofAuto();
        charBuffer = arena.allocate(ValueLayout.JAVA_CHAR);

    }

    public void startFrame(MemorySegment hdc) {
        this.currentHdc = hdc;
    }

    // =========================================================================
    // Font Registry
    // =========================================================================


    /**
     * Handle to a registered font. Direct Win32 HFONT, no SWT.
     */
    public class FontRef implements IFontRef {
        private final FontStyle fontStyle;
        private final MemorySegment hFont;
        private final GDI32.TextMetrics metrics;

        // Cached metrics (all in pixels)
        private final int ascent;
        private final int descent;
        private final int lineGap;
        private final int characterBodyHeight;
        private final int cellHeight;
        //private final int color;

        // Measurement resources (owned by this FontRef)
        private final MemorySegment measurementHdc;
        private final MemorySegment previousFont;
        private final Arena arena;
        private final MemorySegment twoCharBuffer;
        private final MemorySegment dxArray;
        private final MemorySegment gcpResults;
        private final HashMap<Integer, Integer> charPairWidthCache = new HashMap<>();

        // Glyph-presence probe resources + cache (for font fallback).
        private final MemorySegment glyphProbeChar;
        private final MemorySegment glyphProbeOut;
        private final HashMap<Character, Boolean> glyphPresenceCache = new HashMap<>();

        private FontRef(FontStyle fontStyle) {
            this.fontStyle = fontStyle;
            this.arena = Arena.ofAuto();

            // Calculate pixel height from logical size
            int pixelHeight;
            if (dpiAware) {
                // Size is in points, convert: points * 96 DPI * scale / 72 points-per-inch
                pixelHeight = (int) (fontStyle.size() * 96.0 * dpiScaleY / 72.0);
            } else {
                // Size is raw pixels
                pixelHeight = fontStyle.size();
            }

            // Create font with negative height (character body height = em height)
            int weight = fontStyle.isBold() ? GDI32.FW_BOLD : GDI32.FW_NORMAL;
            this.hFont = GDI32.CreateFontW(
                    -pixelHeight,
                    fontStyle.name(),
                    weight,
                    fontStyle.isItalic(),
                    fontStyle.isUnderline(),
                    fontStyle.isStrikethrough(),
                    arena
            );
            //this.color = fontStyle.color();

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
            this.glyphProbeChar = arena.allocate(ValueLayout.JAVA_CHAR);
            this.glyphProbeOut = arena.allocate(ValueLayout.JAVA_SHORT);
        }

        public MemorySegment getHFont() {
            return hFont;
        }

        /** Whether this font has a real glyph for {@code ch} (cached). */
        public boolean hasGlyph(char ch) {
            Boolean cached = glyphPresenceCache.get(ch);
            if (cached != null) return cached;
            boolean present = GDI32.HasGlyph(measurementHdc, ch, glyphProbeChar, glyphProbeOut);
            glyphPresenceCache.put(ch, present);
            return present;
        }

        public GDI32.TextMetrics getMetrics() {
            return metrics;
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
            return fontStyle.name();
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
        public FontStyle getTargetLogicalFontData() {
            return fontStyle;
        }
    } // FontRef

    private final Map<FontStyle, FontRef> fontIndex = new HashMap<>();

    // Font-fallback chain: when the primary font lacks a glyph, try these faces
    // (in order) at the same size. Covers symbols/emoji a programming font omits
    // (e.g. JetBrains Mono has no U+23F5 ⏵). Built lazily, cached per size.
    private static final String[] FALLBACK_FACES = {
            "Segoe UI Symbol", "Segoe UI Emoji", "Segoe UI Historic"
    };

    /**
     * Resolve which font should draw {@code ch}: the primary if it has the glyph,
     * otherwise the first fallback face that does; failing all, the primary
     * (which will show notdef).
     */
    private FontRef resolveFontFor(FontRef primary, char ch) {
        if (primary.hasGlyph(ch)) {
            return primary;
        }
        FontStyle base = primary.getTargetLogicalFontData();
        for (String face : FALLBACK_FACES) {
            FontRef fb = registerFont(new FontStyle(face, base.size(),
                    base.isBold(), base.isItalic(), base.isUnderline(), base.isStrikethrough()));
            if (fb.hasGlyph(ch)) {
                return fb;
            }
        }
        return primary;
    }


    /**
     * Register a font for use. If the same FontData was already registered,
     * returns the existing FontRef (getOrCreate semantics).
     *
     * @param fd Font data describing the font
     */
    public FontRef registerFont(FontStyle fd) {
        return fontIndex.computeIfAbsent(fd, FontRef::new);
    }

    @Override
    public void fillBackground(int colorRef) {
        if (currentHdc == null) return;

        MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
        GDI32.SelectObject(currentHdc, dcBrush);
        GDI32.SetDCBrushColor(currentHdc, colorRef);

        MemorySegment nullPen = GDI32.GetStockObject(GDI32.NULL_PEN);
        GDI32.SelectObject(currentHdc, nullPen);

        GDI32.Rectangle(currentHdc, 0, 0, physicalWidth, physicalHeight);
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

        GDI32.Rectangle(currentHdc, x, y, x + width, y + height);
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

        GDI32.Rectangle(currentHdc, x, y, x + width, y + height);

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

    // =========================================================================
    // Dispose
    // =========================================================================

    public void dispose() {
        for (FontRef ref : fontIndex.values()) {
            ref.dispose();
        }
        fontIndex.clear();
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
        return registerFont(new FontStyle(fontName, height));
    }

    @Override
    public IFontRef getOrCreateFontRef(FontStyle fontStyle) {
        return registerFont(fontStyle);
    }

    public void setPhysicalHeight(int physicalHeight) {
        this.physicalHeight = physicalHeight;
    }

    public void setPhysicalWidth(int physicalWidth) {
        this.physicalWidth = physicalWidth;
    }

    @Override
    public int getScrollX() {
        return scrollX;
    }

    public void setScrollX(int scrollX) {
        this.scrollX = scrollX;
    }

    @Override
    public int getScrollY() {
        return scrollY;
    }

    public void setScrollY(int scrollY) {
        this.scrollY = scrollY;
    }

    @Override
    public void drawChar(int x, int y, char c, int colorRef, IFontRef fontRef) {
        drawCharFit(x, y, c, colorRef, fontRef, Integer.MAX_VALUE, 0);
    }

    /**
     * Draw a single char, shrinking the font if the glyph is wider than
     * {@code cellW} so it FITS inside one cell. Used by the terminal: fallback
     * fonts (symbols/emoji) often draw wider than the monospace cell, which would
     * otherwise bleed into the neighbouring cell. The glyph is centred in the
     * cell (width {@code cellW}, height {@code cellH}).
     *
     * @param cellW max width in pixels (Integer.MAX_VALUE = no shrink)
     * @param cellH cell height in pixels (for vertical centring; 0 = no centring)
     */
    public void drawCharFit(int x, int y, char c, int colorRef, IFontRef fontRef, int cellW, int cellH) {
        if (currentHdc == null) return;

        // Per-glyph font fallback: if the requested font lacks this glyph, draw
        // it with a fallback font that has it (e.g. symbols/emoji).
        FontRef resolved = resolveFontFor((FontRef) fontRef, c);

        int drawX = x;
        int drawY = y;

        if (cellW != Integer.MAX_VALUE) {
            int glyphW = resolved.getTextWidth(String.valueOf(c));
            if (glyphW > cellW && glyphW > 0) {
                // Shrink the point size toward the cell width, but DON'T scale by
                // the raw advance ratio — that advance includes side bearings, so
                // it over-shrinks and the glyph looks tiny. Floor the scale so
                // symbols stay legible; a little overflow into the (usually blank)
                // neighbouring cell is preferable to a shrunken glyph.
                double scale = cellW / (double) glyphW;
                double MIN_SCALE = 0.8;
                if (scale < MIN_SCALE) scale = MIN_SCALE;

                FontStyle base = resolved.getTargetLogicalFontData();
                int newSize = Math.max(1, (int) Math.round(base.size() * scale));
                if (newSize < base.size()) {
                    FontRef smaller = registerFont(new FontStyle(base.name(), newSize,
                            base.isBold(), base.isItalic(), base.isUnderline(), base.isStrikethrough()));
                    // Centre the smaller glyph in the cell.
                    int sw = smaller.getTextWidth(String.valueOf(c));
                    drawX = x + (cellW - sw) / 2;   // may be slightly negative if it still overflows
                    if (cellH > 0) {
                        drawY = y + Math.max(0, (cellH - smaller.getCellHeight()) / 2);
                    }
                    resolved = smaller;
                }
            }
        }

        GDI32.SelectObject(currentHdc, resolved.getHFont());
        GDI32.SetTextColor(currentHdc, colorRef);
        charBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
        GDI32.ExtTextOutW(currentHdc, drawX, drawY, charBuffer, 1);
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
