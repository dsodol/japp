package com.sodol.japp.ui;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.ui.d2d.D2D_DrawingSurface;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.internal.win32.PAINTSTRUCT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DS_CanvasBase;
import org.eclipse.swt.widgets.ScrollBar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;

/**
 * Canvas with switchable GDI/D2D rendering backends.
 *
 * <p>This canvas supports runtime switching between GDI (software) and Direct2D
 * (hardware-accelerated) rendering. It implements IDrawingSurface so subclasses
 * can call drawing methods directly on {@code this}.</p>
 *
 * <h2>Usage</h2>
 * <pre>
 * public class MyCanvas extends DS_Canvas2 {
 *     public MyCanvas(Composite parent, int style, LogicalFontData defaultFont) {
 *         super(parent, style, defaultFont);
 *     }
 *
 *     {@literal @}Override
 *     protected void paint() {
 *         super.paint();  // fills background
 *         setTextColor(0, 0, 0);
 *         drawText(10, 10, "Hello!");
 *     }
 * }
 *
 * // Runtime backend switching
 * canvas.setBackend(DS_Canvas2.Backend.GDI);
 * canvas.setBackend(DS_Canvas2.Backend.D2D);
 * </pre>
 */
public class DS_Canvas2 extends DS_CanvasBase implements IDrawingSurface, IFontRefProvider {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // =========================================================================
    // Backend Selection
    // =========================================================================

    public enum Backend { GDI, D2D }

    private Backend backend = Backend.D2D;

    // =========================================================================
    // D2D Backend (used when backend == D2D)
    // =========================================================================

    private D2D_DrawingSurface d2dSurface;
    private boolean d2dSurfaceValid = false;

    // =========================================================================
    // GDI Backend State (used when backend == GDI)
    // =========================================================================

    // GDI color state
    private int gdiBackgroundColor = GDI32.RGB(255, 255, 255);
    private int gdiFillColor = GDI32.RGB(255, 255, 255);
    private int gdiLineColor = GDI32.RGB(0, 0, 0);
    private int gdiTextColor = GDI32.RGB(0, 0, 0);

    // GDI paint state (valid only during paint cycle)
    private MemorySegment gdiCurrentHdc;
    private GC gdiCurrentGC;

    // GDI font registry
    private final Map<LogicalFontData, GdiFontRef> gdiFontRegistry = new HashMap<>();
    private GdiFontRef gdiDefaultFont;
    private GdiFontRef gdiCurrentFont;

    // GDI FFM resources
    private final Arena gdiArena;
    private final MemorySegment gdiCharBuffer;

    // =========================================================================
    // Wrapper Font Registry (survives backend switches)
    // =========================================================================

    private final Map<LogicalFontData, WrapperFontRef> fontRegistry = new HashMap<>();
    private WrapperFontRef defaultFontRef;
    private WrapperFontRef currentFontRef;

    // =========================================================================
    // Common State
    // =========================================================================

    private final LogicalFontData defaultFontData;
    private int width;
    private int height;

    // =========================================================================
    // GDI FontRef Inner Class
    // =========================================================================

    /**
     * GDI font reference with SWT Font and metrics.
     */
    public class GdiFontRef implements IFontRef {
        private final Font font;
        private final GDI32.TextMetrics metrics;
        private final LogicalFontData logicalFontData;
        private final FontData fontData;

        // Measurement resources
        private final GC measurementGC;
        private final MemorySegment hdcSeg;
        private final Arena arena;
        private final MemorySegment twoCharBuffer;
        private final MemorySegment dxArray;
        private final MemorySegment gcpResults;

        private GdiFontRef(LogicalFontData logicalFontData) {
            this.logicalFontData = logicalFontData;
            this.fontData = fontDataFromLogicalFontData(logicalFontData);
            this.font = new Font(getDisplay(), fontData);
            this.metrics = getGdiTextMetrics(font);

            // Initialize measurement resources
            this.measurementGC = new GC(DS_Canvas2.this);
            this.measurementGC.setFont(font);
            long hdc = measurementGC.prepareAndGetHandle(true);
            this.hdcSeg = MemorySegment.ofAddress(hdc);

            this.arena = Arena.ofAuto();
            this.twoCharBuffer = arena.allocate(ValueLayout.JAVA_CHAR, 2);
            this.dxArray = arena.allocate(ValueLayout.JAVA_INT, 2);
            this.gcpResults = arena.allocate(GDI32.GCP_RESULTSW);
        }

        public Font getFont() { return font; }
        public GDI32.TextMetrics getMetrics() { return metrics; }

        @Override public int getAscent() { return metrics.ascent(); }
        @Override public int getDescent() { return metrics.descent(); }
        @Override public int getHeight() { return metrics.height(); }
        @Override public String getName() { return fontData.getName(); }
        @Override public boolean isBold() { return metrics.isBold(); }
        @Override public boolean isItalic() { return metrics.italic(); }

        @Override
        public int[] getCharacterPositions(String text) {
            return getGdiCharacterPositions(text, this);
        }

        @Override
        public int getCharPairWidth(char first, char second) {
            twoCharBuffer.setAtIndex(ValueLayout.JAVA_CHAR, 0, first);
            twoCharBuffer.setAtIndex(ValueLayout.JAVA_CHAR, 1, second);
            return GDI32.GetCharPairWidth(hdcSeg, twoCharBuffer, dxArray, gcpResults);
        }

        void dispose() {
            if (measurementGC != null && !measurementGC.isDisposed()) {
                measurementGC.dispose();
            }
            if (font != null && !font.isDisposed()) {
                font.dispose();
            }
        }
    }

    // =========================================================================
    // Wrapper FontRef (survives backend switches)
    // =========================================================================

    /**
     * Wrapper font reference that delegates to the current backend's font.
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
                if (backend == Backend.D2D && d2dSurface != null) {
                    this.backendRef = d2dSurface.getOrCreateFontRef(data);
                } else {
                    this.backendRef = getOrCreateGdiFontRef(data);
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
            int[] positions = new int[text.length()];
            int avgWidth = Math.round(data.getSize() * 0.6f);
            for (int i = 0; i < text.length(); i++) {
                positions[i] = i * avgWidth;
            }
            return positions;
        }

        @Override public boolean isBold() { return data.isBold(); }
        @Override public boolean isItalic() { return data.isItalic(); }

        @Override
        public int getCharPairWidth(char first, char second) {
            if (backendRef != null) {
                return backendRef.getCharPairWidth(first, second);
            }
            return Math.round(data.getSize() * 0.6f);
        }

        public IFontRef getBackendRef() { return backendRef; }
        public LogicalFontData getLogicalFontData() { return data; }
    }

    // =========================================================================
    // Static Converters
    // =========================================================================

    public static FontData fontDataFromLogicalFontData(LogicalFontData logicalFontData) {
        FontData fontData = new FontData(logicalFontData.getName(), logicalFontData.getSize(), 0);
        if (logicalFontData.isBold()) {
            fontData.setStyle(fontData.getStyle() | SWT.BOLD);
        }
        if (logicalFontData.isItalic()) {
            fontData.setStyle(fontData.getStyle() | SWT.ITALIC);
        }
        return fontData;
    }

    public static LogicalFontData logicalFontDataFromFontData(FontData fd) {
        LogicalFontData logicalFontData = new LogicalFontData(fd.getName(), fd.getHeight());
        if ((fd.getStyle() & SWT.BOLD) != 0) {
            logicalFontData.setBold(true);
        }
        if ((fd.getStyle() & SWT.ITALIC) != 0) {
            logicalFontData.setItalic(true);
        }
        return logicalFontData;
    }

    // =========================================================================
    // Constructor
    // =========================================================================

    public DS_Canvas2(Composite parent, int style, LogicalFontData defaultFontData) {
        super(parent, style);
        this.defaultFontData = defaultFontData;

        // Initialize GDI FFM resources
        gdiArena = Arena.ofAuto();
        gdiCharBuffer = gdiArena.allocate(ValueLayout.JAVA_CHAR);

        // Get initial size
        var size = getSize();
        this.width = Math.max(size.x, 1);
        this.height = Math.max(size.y, 1);

        // Initialize GDI fonts
        gdiDefaultFont = getOrCreateGdiFontRef(defaultFontData);
        gdiCurrentFont = gdiDefaultFont;

        // Create wrapper fonts
        defaultFontRef = getOrCreateWrapperFontRef(defaultFontData);
        currentFontRef = defaultFontRef;

        // Create D2D surface (default backend)
        createD2DSurface();

        log.trace("DS_Canvas2 created with {} backend, font: {}", backend, defaultFontData);
    }

    // =========================================================================
    // Backend Switching
    // =========================================================================

    public Backend getBackend() {
        return backend;
    }

    public void setBackend(Backend newBackend) {
        if (newBackend == backend) return;

        log.info("Switching backend from {} to {}", backend, newBackend);

        // Dispose old D2D surface if switching away from D2D
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.dispose();
            d2dSurface = null;
            d2dSurfaceValid = false;
        }

        backend = newBackend;

        // Create D2D surface if switching to D2D
        if (backend == Backend.D2D) {
            createD2DSurface();
        }

        // Rebind all wrapper fonts to new backend
        for (WrapperFontRef ref : fontRegistry.values()) {
            ref.rebind();
        }

        redraw();
    }

    private void createD2DSurface() {
        if (d2dSurface != null) {
            d2dSurface.dispose();
        }

        try {
            d2dSurface = new D2D_DrawingSurface(getHwnd(), width, height, defaultFontData);
            d2dSurfaceValid = true;

            // Rebind all wrapper fonts to D2D backend
            for (WrapperFontRef ref : fontRegistry.values()) {
                ref.rebind();
            }

            log.trace("D2D surface created: {}x{}", width, height);
        } catch (Exception e) {
            log.error("Failed to create D2D surface, falling back to GDI", e);
            d2dSurfaceValid = false;
            backend = Backend.GDI;
        }
    }

    // =========================================================================
    // GDI Font Management
    // =========================================================================

    private GdiFontRef getOrCreateGdiFontRef(LogicalFontData fontData) {
        return gdiFontRegistry.computeIfAbsent(fontData, GdiFontRef::new);
    }

    private GDI32.TextMetrics getGdiTextMetrics(Font font) {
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
                16, 13, 3, 0, 0, 8, 16,
                400, 0, 96, 96,
                ' ', '~', '?', ' ',
                false, false, false,
                0, 0
        );
    }

    private int[] getGdiCharacterPositions(String text, GdiFontRef font) {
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
    // Wrapper Font Management
    // =========================================================================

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

    @Override
    public void setFont(IFontRef fontRef) {
        if (fontRef instanceof WrapperFontRef wrapper) {
            this.currentFontRef = wrapper;

            // Update backend font
            if (backend == Backend.D2D && d2dSurface != null && wrapper.getBackendRef() != null) {
                d2dSurface.setFont(wrapper.getBackendRef());
            } else if (backend == Backend.GDI && wrapper.getBackendRef() instanceof GdiFontRef gdiRef) {
                gdiCurrentFont = gdiRef;
                if (gdiCurrentGC != null) {
                    gdiCurrentGC.setFont(gdiRef.getFont());
                }
            }
        }
    }

    @Override
    public IFontRef getDefaultFont() {
        return defaultFontRef;
    }

    public WrapperFontRef getCurrentFont() {
        return currentFontRef;
    }

    // =========================================================================
    // Paint Handling
    // =========================================================================

    @Override
    protected boolean handlePaint(long hwnd) {
        PAINTSTRUCT ps = new PAINTSTRUCT();
        beginPaint(ps);
        try {
            if (backend == Backend.D2D) {
                if (!d2dSurfaceValid || d2dSurface == null) {
                    return false;  // Let SWT handle it
                }

                // Set current font on D2D surface
                if (currentFontRef != null && currentFontRef.getBackendRef() != null) {
                    d2dSurface.setFont(currentFontRef.getBackendRef());
                }

                d2dSurface.beginDraw();
                try {
                    paint();
                } catch (Exception e) {
                    log.error("Error in paint()", e);
                } finally {
                    try {
                        if (!d2dSurface.endDraw()) {
                            log.warn("D2D render target lost, recreating...");
                            d2dSurfaceValid = false;
                            getDisplay().asyncExec(this::createD2DSurface);
                        }
                    } catch (Exception e) {
                        log.error("Error in endDraw()", e);
                        d2dSurfaceValid = false;
                    }
                }
            } else {
                // GDI path
                GC gc = new GC(this);
                try {
                    gdiCurrentGC = gc;
                    gdiCurrentGC.setFont(gdiCurrentFont.getFont());
                    long hdc = gdiCurrentGC.prepareAndGetHandle(true);
                    gdiCurrentHdc = MemorySegment.ofAddress(hdc);

                    paint();
                } catch (Exception e) {
                    log.error("Error in paint()", e);
                } finally {
                    gdiCurrentHdc = null;
                    gdiCurrentGC = null;
                    gc.dispose();
                }
            }
        } finally {
            endPaint(ps);
        }
        return true;
    }

    @Override
    protected boolean handleEraseBackground(long hwnd, long hdc) {
        return true;  // Prevent Windows from erasing - we fill the whole area
    }

    @Override
    protected void handleResize(long hwnd, int width, int height) {
        if (width <= 0 || height <= 0) return;

        this.width = width;
        this.height = height;

        if (backend == Backend.D2D && d2dSurface != null && d2dSurfaceValid) {
            try {
                d2dSurface.resize(width, height);
            } catch (Exception e) {
                log.error("Error in handleResize", e);
                d2dSurfaceValid = false;
            }
        }
    }

    /**
     * Override to perform custom painting.
     * Call super.paint() first to fill background.
     */
    protected void paint() {
        fillBackground();
    }

    // =========================================================================
    // IDrawingSurface Implementation - Color Setters
    // =========================================================================

    @Override
    public void setBackgroundColor(int r, int g, int b) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.setBackgroundColor(r, g, b);
        } else {
            gdiBackgroundColor = GDI32.RGB(r, g, b);
        }
    }

    @Override
    public void setFillColor(int r, int g, int b) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.setFillColor(r, g, b);
        } else {
            gdiFillColor = GDI32.RGB(r, g, b);
        }
    }

    @Override
    public void setLineColor(int r, int g, int b) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.setLineColor(r, g, b);
        } else {
            gdiLineColor = GDI32.RGB(r, g, b);
        }
    }

    @Override
    public void setTextColor(int r, int g, int b) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.setTextColor(r, g, b);
        } else {
            gdiTextColor = GDI32.RGB(r, g, b);
        }
    }

    @Override
    public void setTextColor(int colorRef) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.setTextColor(colorRef);
        } else {
            gdiTextColor = colorRef;
        }
    }

    // =========================================================================
    // IDrawingSurface Implementation - Drawing Operations
    // =========================================================================

    @Override
    public void fillBackground() {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.fillBackground();
        } else {
            gdiFillBackground();
        }
    }

    private void gdiFillBackground() {
        if (gdiCurrentHdc == null) return;

        MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
        GDI32.SelectObject(gdiCurrentHdc, dcBrush);
        GDI32.SetDCBrushColor(gdiCurrentHdc, gdiBackgroundColor);

        MemorySegment nullPen = GDI32.GetStockObject(GDI32.NULL_PEN);
        GDI32.SelectObject(gdiCurrentHdc, nullPen);

        GDI32.Rectangle(gdiCurrentHdc, 0, 0, width + 1, height + 1);
    }

    @Override
    public void fillRect(int x, int y, int w, int h) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.fillRect(x, y, w, h);
        } else {
            gdiFillRect(x, y, w, h, gdiFillColor);
        }
    }

    @Override
    public void fillRect(int x, int y, int w, int h, int colorRef) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.fillRect(x, y, w, h, colorRef);
        } else {
            gdiFillRect(x, y, w, h, colorRef);
        }
    }

    private void gdiFillRect(int x, int y, int w, int h, int colorRef) {
        if (gdiCurrentHdc == null) return;

        MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
        GDI32.SelectObject(gdiCurrentHdc, dcBrush);
        GDI32.SetDCBrushColor(gdiCurrentHdc, colorRef);

        MemorySegment nullPen = GDI32.GetStockObject(GDI32.NULL_PEN);
        GDI32.SelectObject(gdiCurrentHdc, nullPen);

        GDI32.Rectangle(gdiCurrentHdc, x, y, x + w + 1, y + h + 1);
    }

    @Override
    public void drawLine(int x1, int y1, int x2, int y2) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.drawLine(x1, y1, x2, y2);
        } else {
            gdiDrawLine(x1, y1, x2, y2, gdiLineColor);
        }
    }

    @Override
    public void drawLine(int x1, int y1, int x2, int y2, int colorRef) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.drawLine(x1, y1, x2, y2, colorRef);
        } else {
            gdiDrawLine(x1, y1, x2, y2, colorRef);
        }
    }

    private void gdiDrawLine(int x1, int y1, int x2, int y2, int colorRef) {
        if (gdiCurrentHdc == null) return;

        MemorySegment dcPen = GDI32.GetStockObject(GDI32.DC_PEN);
        GDI32.SelectObject(gdiCurrentHdc, dcPen);
        GDI32.SetDCPenColor(gdiCurrentHdc, colorRef);

        GDI32.MoveToEx(gdiCurrentHdc, x1, y1);
        GDI32.LineTo(gdiCurrentHdc, x2, y2);
    }

    @Override
    public void drawChar(int x, int y, char c) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.drawChar(x, y, c);
        } else {
            gdiDrawChar(x, y, c, gdiTextColor);
        }
    }

    @Override
    public void drawChar(int x, int y, char c, int colorRef) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.drawChar(x, y, c, colorRef);
        } else {
            gdiDrawChar(x, y, c, colorRef);
        }
    }

    private void gdiDrawChar(int x, int y, char c, int colorRef) {
        if (gdiCurrentHdc == null || gdiCurrentGC == null) return;

        gdiCurrentGC.setFont(gdiCurrentFont.getFont());
        long hdc = gdiCurrentGC.prepareAndGetHandle(true);
        gdiCurrentHdc = MemorySegment.ofAddress(hdc);

        GDI32.SetTextColor(gdiCurrentHdc, colorRef);
        gdiCharBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
        GDI32.ExtTextOutW(gdiCurrentHdc, x, y, gdiCharBuffer, 1);
    }

    @Override
    public void drawText(int x, int y, String s) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.drawText(x, y, s);
        } else {
            gdiDrawText(x, y, s, gdiTextColor);
        }
    }

    @Override
    public void drawText(int x, int y, String s, int colorRef) {
        if (backend == Backend.D2D && d2dSurface != null) {
            d2dSurface.drawText(x, y, s, colorRef);
        } else {
            gdiDrawText(x, y, s, colorRef);
        }
    }

    private void gdiDrawText(int x, int y, String s, int colorRef) {
        if (gdiCurrentHdc == null || gdiCurrentGC == null || s == null || s.isEmpty()) return;

        gdiCurrentGC.setFont(gdiCurrentFont.getFont());
        long hdc = gdiCurrentGC.prepareAndGetHandle(true);
        gdiCurrentHdc = MemorySegment.ofAddress(hdc);

        GDI32.SetTextColor(gdiCurrentHdc, colorRef);

        char[] chars = s.toCharArray();
        try (Arena tempArena = Arena.ofConfined()) {
            MemorySegment strBuf = tempArena.allocate(ValueLayout.JAVA_CHAR, chars.length);
            for (int i = 0; i < chars.length; i++) {
                strBuf.setAtIndex(ValueLayout.JAVA_CHAR, i, chars[i]);
            }
            GDI32.ExtTextOutW(gdiCurrentHdc, x, y, strBuf, chars.length);
        }
    }

    // =========================================================================
    // IDrawingSurface Implementation - Text Measurement
    // =========================================================================

    @Override
    public int getTextWidth(String s) {
        if (backend == Backend.D2D && d2dSurface != null) {
            // Set current font before measuring
            if (currentFontRef != null && currentFontRef.getBackendRef() != null) {
                d2dSurface.setFont(currentFontRef.getBackendRef());
            }
            return d2dSurface.getTextWidth(s);
        } else {
            return gdiGetTextWidth(s);
        }
    }

    private int gdiGetTextWidth(String s) {
        if (s == null || s.isEmpty()) return 0;

        GC gc = new GC(this);
        gc.setFont(gdiCurrentFont.getFont());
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

    @Override
    public int getCharWidth(char c) {
        if (backend == Backend.D2D && d2dSurface != null) {
            return d2dSurface.getCharWidth(c);
        } else {
            return gdiGetCharWidth(c);
        }
    }

    private int gdiGetCharWidth(char c) {
        GC gc = new GC(this);
        gc.setFont(gdiCurrentFont.getFont());
        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        int width = 0;
        try (Arena tempArena = Arena.ofConfined()) {
            gdiCharBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
            GDI32.TextExtent ext = GDI32.GetTextExtentPoint32W(hdcSeg, gdiCharBuffer, 1, tempArena);
            if (ext != null) {
                width = ext.cx();
            }
        }

        gc.dispose();
        return width;
    }

    @Override
    public int getTextHeight() {
        if (backend == Backend.D2D && d2dSurface != null) {
            return d2dSurface.getTextHeight();
        } else {
            return currentFontRef != null ? currentFontRef.getHeight() : 16;
        }
    }

    // =========================================================================
    // IDrawingSurface Implementation - Dimensions
    // =========================================================================

    @Override
    public int getCanvasWidth() {
        ScrollBar vBar = getVerticalBar();
        int scrollbarWidth = (vBar != null && vBar.isVisible()) ? vBar.getSize().x : 0;
        return width - scrollbarWidth;
    }

    @Override
    public int getCanvasHeight() {
        ScrollBar hBar = getHorizontalBar();
        int scrollbarHeight = (hBar != null && hBar.isVisible()) ? hBar.getSize().y : 0;
        return height - scrollbarHeight;
    }

    @Override
    public int getPhysicalWidth() {
        return width;
    }

    @Override
    public int getPhysicalHeight() {
        return height;
    }

    @Override
    public int getScrollX() {
        ScrollBar hBar = getHorizontalBar();
        return hBar != null ? hBar.getSelection() : 0;
    }

    @Override
    public int getScrollY() {
        ScrollBar vBar = getVerticalBar();
        return vBar != null ? vBar.getSelection() : 0;
    }

    protected void updatePhysicalDimensions() {
        int[] rect = User32.GetClientRect(handle);
        if (rect != null) {
            width = rect[2];
            height = rect[3];
        } else {
            var size = getSize();
            width = Math.max(size.x, 1);
            height = Math.max(size.y, 1);
        }
    }

    // =========================================================================
    // Surface Access
    // =========================================================================

    public D2D_DrawingSurface getD2DSurface() {
        return d2dSurface;
    }

    public boolean isSurfaceValid() {
        return backend == Backend.D2D ? d2dSurfaceValid : true;
    }

    // =========================================================================
    // Dispose
    // =========================================================================

    @Override
    public void dispose() {
        if (d2dSurface != null) {
            d2dSurface.dispose();
            d2dSurface = null;
        }

        for (GdiFontRef ref : gdiFontRegistry.values()) {
            ref.dispose();
        }
        gdiFontRegistry.clear();

        fontRegistry.clear();
        super.dispose();
    }
}
