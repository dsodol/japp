package com.sodol.japp.ui;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.ScrollBar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;

/**
 * Reusable SWT component for rendering monospaced text using WinAPI.
 *
 * <p>Uses WinAPI ExtTextOutW for pixel-perfect character placement,
 * avoiding DPI scaling issues that occur with SWT's drawText.</p>
 *
 * <h2>Usage</h2>
 * <p>Extend this class and override {@link #paint(Event)} to draw text:</p>
 * <pre>
 * public class MyTextView extends MonoSpaceFontTextRenderer {
 *     private List&lt;String&gt; lines;
 *
 *     protected void paint(Event event) {
 *         super.paint(event);  // setup + background, gutter, grid
 *
 *         for (int row = getFirstVisibleRow(); row <= getLastVisibleRow(); row++) {
 *             String line = lines.get(row);
 *             for (int col = 0; col < line.length(); col++) {
 *                 drawChar(col, row, line.charAt(col), fgColor, null);
 *             }
 *         }
 *
 *         drawCaret();  // draw caret on top of content
 *     }
 * }
 * </pre>
 *
 * <h2>Features</h2>
 * <ul>
 *   <li>Automatic scrollbar management</li>
 *   <li>Optional line number gutter</li>
 *   <li>Optional character grid</li>
 *   <li>Viewport query for efficient rendering</li>
 * </ul>
 */
public class MonoSpaceFontTextRenderer extends Canvas {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Font management (component owns the Font)
    protected Font font;
    protected FontData fontData;
    protected int charWidth;
    protected int lineHeight;

    // Content size (for scrollbar calculation)
    protected int totalColumns = 80;
    protected int totalRows = 25;

    // Scroll position (in character/row units, not pixels)
    protected int scrollCol = 0;  // columns scrolled horizontally
    protected int scrollRow = 0;  // rows scrolled vertically

    // Physical dimensions (from WinAPI, not SWT)
    protected int physicalWidth;
    protected int physicalHeight;

    // Viewport (calculated during paint)
    protected int firstVisibleRow;
    protected int lastVisibleRow;
    protected int firstVisibleColumn;
    protected int lastVisibleColumn;

    // Options
    protected boolean gutterVisible = false;
    protected boolean gridVisible = false;
    protected Color backgroundColor;
    protected int gutterColumns = 0;  // number of character columns for gutter
    protected int gutterWidth = 0;    // gutterColumns * charWidth (pixels)

    // Caret
    protected boolean caretEnabled = false;
    protected boolean caretBlinking = true;
    protected int caretCol = 0;
    protected int caretRow = 0;
    protected boolean caretVisible = true;  // toggled by blink timer
    protected Runnable blinkTimer;
    protected static final int BLINK_INTERVAL_MS = 530;

    // FFM resources - allocated ONCE, reused for all drawing
    protected final Arena arena;
    protected final MemorySegment charBuffer;

    // Paint state (valid only during paint)
    protected GC currentGC;
    protected MemorySegment currentHdc;

    // Paint stats (accumulated, cleared on getStats())
    protected int paintCount;
    protected long totalPaintTimeNs;
    protected long minPaintTimeNs = Long.MAX_VALUE;
    protected long maxPaintTimeNs;
    protected long statsStartTimeNs;

    /**
     * Create a MonoCanvas with scrollbars.
     *
     * @param parent Parent composite
     * @param style  SWT style (SWT.DOUBLE_BUFFERED recommended)
     */
    public MonoSpaceFontTextRenderer(Composite parent, int style) {
        super(parent, style | SWT.V_SCROLL | SWT.H_SCROLL | SWT.DOUBLE_BUFFERED);

        // Allocate FFM buffer ONCE
        arena = Arena.ofAuto();
        charBuffer = arena.allocate(ValueLayout.JAVA_CHAR);

        setupScrollbars();
        setupPaintListener();
        setupResizeListener();

        log.trace("MonoCanvas created");
    }

    // =========================================================================
    // Configuration
    // =========================================================================

    /**
     * Set the font for rendering. Component owns the Font and will dispose it.
     *
     * @param fd FontData describing the font
     */
    public void setFontData(FontData fd) {
        if (font != null && !font.isDisposed()) {
            font.dispose();
        }
        this.fontData = fd;
        this.font = new Font(getDisplay(), fd);
        measureFont();
        updateGutterWidth();
        updateScrollBars();
        redraw();
    }

    /**
     * Set the total content size in characters. Used for scrollbar range.
     *
     * @param columns Total number of columns
     * @param rows    Total number of rows
     */
    public void setContentSize(int columns, int rows) {
        this.totalColumns = columns;
        this.totalRows = rows;
        updateGutterWidth();
        updateScrollBars();
        redraw();
    }

    /**
     * Show or hide the line number gutter.
     */
    public void setGutterVisible(boolean visible) {
        this.gutterVisible = visible;
        updateGutterWidth();
        updateScrollBars();
        redraw();
    }

    public boolean isGutterVisible() {
        return gutterVisible;
    }

    /**
     * Show or hide the character grid.
     */
    public void setGridVisible(boolean visible) {
        this.gridVisible = visible;
        redraw();
    }

    /**
     * Set the background color for the canvas.
     * Pass null to use default.
     */
    public void setBackgroundColor(Color color) {
        this.backgroundColor = color;
        super.setBackground(color);
        redraw();
    }

    // =========================================================================
    // Viewport Query
    // =========================================================================

    public int getFirstVisibleRow() {
        return firstVisibleRow;
    }

    public int getLastVisibleRow() {
        return lastVisibleRow;
    }

    public int getFirstVisibleColumn() {
        return firstVisibleColumn;
    }

    public int getLastVisibleColumn() {
        return lastVisibleColumn;
    }

    public int getVisibleRows() {
        return lastVisibleRow - firstVisibleRow + 1;
    }

    public int getVisibleColumns() {
        return lastVisibleColumn - firstVisibleColumn + 1;
    }

    public int getCharWidth() {
        return charWidth;
    }

    public int getLineHeight() {
        return lineHeight;
    }

    // =========================================================================
    // Scrolling
    // =========================================================================

    /**
     * Scroll to show the specified row and column at top-left.
     *
     * @param row Content row (0-based)
     * @param col Content column (0-based)
     */
    public void scrollTo(int row, int col) {
        scrollRow = Math.max(0, row);
        scrollCol = Math.max(0, col);
        updateScrollBarPositions();
        redraw();
    }

    /**
     * Ensure the specified row and column are visible.
     *
     * @param row Content row (0-based)
     * @param col Content column (0-based)
     */
    public void ensureVisible(int row, int col) {
        if (charWidth == 0 || lineHeight == 0) return;

        // Calculate visible area in character units
        int visibleRows = physicalHeight / lineHeight;
        int visibleCols = (physicalWidth - gutterWidth) / charWidth;

        // Already visible - nothing to do
        if (col >= scrollCol && col < scrollCol + visibleCols &&
            row >= scrollRow && row < scrollRow + visibleRows) {
            return;
        }

        // Scroll horizontally if needed
        if (col < scrollCol) {
            scrollCol = col;
        } else if (col >= scrollCol + visibleCols) {
            scrollCol = col - visibleCols + 1;
        }

        // Scroll vertically if needed
        if (row < scrollRow) {
            scrollRow = row;
        } else if (row >= scrollRow + visibleRows) {
            scrollRow = row - visibleRows + 1;
        }

        scrollCol = Math.max(0, scrollCol);
        scrollRow = Math.max(0, scrollRow);

        updateScrollBarPositions();
        redraw();
    }

    // =========================================================================
    // Protected API (for subclasses)
    // =========================================================================

    /**
     * Override to draw content. Subclass has full control over paint flow.
     * Default implementation sets up GC, calculates viewport, draws background,
     * gutter (if enabled), and grid (if enabled).
     * Subclass should call super.paint(event), then draw content, then call drawCaret().
     *
     * @param event SWT paint event
     */
    protected void paint(Event event) {
        if (font == null) return;

        currentGC = event.gc;
        currentGC.setFont(font);

        updatePhysicalDimensions();
        calculateViewport();

        // Prepare HDC for drawChar calls
        long hdc = currentGC.prepareAndGetHandle(true);
        currentHdc = MemorySegment.ofAddress(hdc);

        // Draw background
        if (backgroundColor != null) {
            currentGC.setBackground(backgroundColor);
            currentGC.fillRectangle(0, 0, physicalWidth, physicalHeight);
        }

        // Draw gutter
        if (gutterVisible) {
            drawGutter(currentGC);
        }

        // Draw grid
        if (gridVisible) {
            drawGrid(currentGC);
        }

        // Start blink timer if caret enabled + blinking + timer not running
        if (caretEnabled && caretBlinking && blinkTimer == null) {
            startBlinkTimer();
        }

        // Subclass draws content and caret by overriding and calling super first
    }

    /**
     * Draw a single character at the specified grid position.
     * Only valid during paint().
     *
     * @param col Column (0-based, content coordinate)
     * @param row Row (0-based, content coordinate)
     * @param c   Character to draw
     * @param fg  Foreground color (text color)
     * @param bg  Background color (null for transparent)
     */
    protected void drawChar(int col, int row, char c, Color fg, Color bg) {
        if (currentGC == null || currentHdc == null) return;
        if (row < firstVisibleRow || row > lastVisibleRow) return;
        if (col < firstVisibleColumn || col > lastVisibleColumn) return;

        // Convert content coordinates to screen coordinates (in character cells)
        int screenCol = gutterColumns + (col - scrollCol);
        int screenRow = row - scrollRow;

        // Screen column must be in content area (>= gutterColumns)
        if (screenCol < gutterColumns) return;

        // Convert to pixels
        int x = screenCol * charWidth;
        int y = screenRow * lineHeight;

        // Draw background if specified (use WinAPI)
        if (bg != null) {
            MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
            GDI32.SelectObject(currentHdc, dcBrush);
            GDI32.SetDCBrushColor(currentHdc, GDI32.RGB(bg.getRed(), bg.getGreen(), bg.getBlue()));
            MemorySegment nullPen = GDI32.GetStockObject(GDI32.NULL_PEN);
            GDI32.SelectObject(currentHdc, nullPen);
            GDI32.Rectangle(currentHdc, x, y, x + charWidth + 1, y + lineHeight + 1);
        }

        // Draw character (always transparent - background already drawn above if needed)
        currentGC.setForeground(fg);
        long hdc = currentGC.prepareAndGetHandle(true);
        currentHdc = MemorySegment.ofAddress(hdc);

        charBuffer.set(ValueLayout.JAVA_CHAR, 0, c);
        GDI32.ExtTextOutW(currentHdc, x, y, charBuffer, 1);
    }

    /**
     * Draw a string starting at the specified grid position.
     * Only valid during paint().
     *
     * @param col Column (0-based)
     * @param row Row (0-based)
     * @param s   String to draw
     * @param fg  Foreground color
     * @param bg  Background color (null for transparent)
     */
    protected void drawString(int col, int row, String s, Color fg, Color bg) {
        for (int i = 0; i < s.length(); i++) {
            drawChar(col + i, row, s.charAt(i), fg, bg);
        }
    }

    /**
     * Draw characters from a CharSequence (String, StringBuffer, etc.) at the specified grid position.
     * Only valid during paint(). Zero allocation — reads directly from the CharSequence.
     *
     * @param col   Column (0-based)
     * @param row   Row (0-based)
     * @param cs    CharSequence to draw from (String, StringBuffer, StringBuilder)
     * @param start Start index (inclusive)
     * @param end   End index (exclusive)
     * @param fg    Foreground color
     * @param bg    Background color (null for transparent)
     */
    protected void drawChars(int col, int row, CharSequence cs, int start, int end, Color fg, Color bg) {
        for (int i = start; i < end; i++) {
            drawChar(col + (i - start), row, cs.charAt(i), fg, bg);
        }
    }

    // =========================================================================
    // Caret
    // =========================================================================

    /**
     * Enable or disable the caret.
     */
    public void setCaretEnabled(boolean enabled) {
        this.caretEnabled = enabled;
        this.caretVisible = true;
        redraw();
    }

    public boolean isCaretEnabled() {
        return caretEnabled;
    }

    /**
     * Enable or disable caret blinking.
     */
    public void setCaretBlinking(boolean blinking) {
        this.caretBlinking = blinking;
        if (!blinking) {
            stopBlinkTimer();
            caretVisible = true;
        }
        redraw();
    }

    public boolean isCaretBlinking() {
        return caretBlinking;
    }

    /**
     * Set caret position in content coordinates.
     */
    public void setCaretPosition(int col, int row) {
        this.caretCol = col;
        this.caretRow = row;
        this.caretVisible = true;  // reset blink on move
        redraw();
    }

    public int getCaretCol() {
        return caretCol;
    }

    public int getCaretRow() {
        return caretRow;
    }

    public void setCaretWidth(int width) {
        this.caretWidth = width;
        redraw();
    }

    public void setCaretColor(int r, int g, int b) {
        this.caretColorRgb = (b << 16) | (g << 8) | r;  // Windows COLORREF is BGR
        redraw();
    }

    protected void startBlinkTimer() {
        if (blinkTimer != null) return;
        if (!caretEnabled || !caretBlinking) return;

        blinkTimer = () -> {
            if (isDisposed() || !caretEnabled || !caretBlinking) {
                stopBlinkTimer();
                return;
            }
            // Check visibility via WinAPI - stop if not visible
            if (!User32.IsWindowVisible(MemorySegment.ofAddress(handle))) {
                stopBlinkTimer();
                return;
            }
            caretVisible = !caretVisible;
            redraw();
            getDisplay().timerExec(BLINK_INTERVAL_MS, blinkTimer);
        };
        getDisplay().timerExec(BLINK_INTERVAL_MS, blinkTimer);
    }

    protected void stopBlinkTimer() {
        if (blinkTimer != null) {
            if (!isDisposed()) {
                getDisplay().timerExec(-1, blinkTimer);
            }
            blinkTimer = null;
        }
        caretVisible = true;
    }

    protected int caretWidth = 2;
    protected int caretColorRgb = 0x000000;  // black

    /**
     * Draw the caret at current position. Call this after drawing content.
     * Only draws if caret is enabled and visible (for blinking).
     */
    protected void drawCaret() {
        if (!caretEnabled || !caretVisible) return;
        if (caretRow < firstVisibleRow || caretRow > lastVisibleRow) return;

        int screenCol = gutterColumns + (caretCol - scrollCol);
        int screenRow = caretRow - scrollRow;

        if (screenCol < gutterColumns) return;

        int x = screenCol * charWidth;
        int y = screenRow * lineHeight;

        long hdc = currentGC.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        // Draw filled rectangle for caret
        MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
        GDI32.SelectObject(hdcSeg, dcBrush);
        GDI32.SetDCBrushColor(hdcSeg, caretColorRgb);
        MemorySegment nullPen = GDI32.GetStockObject(GDI32.NULL_PEN);
        GDI32.SelectObject(hdcSeg, nullPen);

        GDI32.Rectangle(hdcSeg, x, y, x + caretWidth + 1, y + lineHeight + 1);
    }

    // =========================================================================
    // Internal: Setup
    // =========================================================================

    protected void setupScrollbars() {
        ScrollBar vBar = getVerticalBar();
        ScrollBar hBar = getHorizontalBar();

        if (vBar != null) {
            vBar.addListener(SWT.Selection, e -> {
                // Scrollbar selection is in pixels, convert to rows
                if (lineHeight > 0) {
                    scrollRow = vBar.getSelection() / lineHeight;
                }
                redraw();
            });
        }

        if (hBar != null) {
            hBar.addListener(SWT.Selection, e -> {
                // Scrollbar selection is in pixels, convert to columns
                if (charWidth > 0) {
                    scrollCol = hBar.getSelection() / charWidth;
                }
                redraw();
            });
        }
    }

    // Standard SWT approach: register paint listener instead of overriding a method.
    // SWT's wmPaint() is package-private, so we can't override it from outside org.eclipse.swt.widgets.
    // We chose not to modify SWT to add an overridable paint method at this time.
    protected void setupPaintListener() {
        addListener(SWT.Paint, this::paintWithTiming);
    }

    private void paintWithTiming(Event event) {
        long start = System.nanoTime();

        paint(event);

        long elapsed = System.nanoTime() - start;
        if (paintCount == 0) {
            statsStartTimeNs = start;
        }
        paintCount++;
        totalPaintTimeNs += elapsed;
        minPaintTimeNs = Math.min(minPaintTimeNs, elapsed);
        maxPaintTimeNs = Math.max(maxPaintTimeNs, elapsed);
    }

    /**
     * Returns accumulated paint stats and clears the counters.
     */
    public String getStats() {
        if (paintCount == 0) {
            return "No paints recorded";
        }
        long elapsedSinceStart = System.nanoTime() - statsStartTimeNs;
        double paintsPerSec = paintCount / (elapsedSinceStart / 1_000_000_000.0);
        double avgMs = (totalPaintTimeNs / (double) paintCount) / 1_000_000.0;
        double minMs = minPaintTimeNs / 1_000_000.0;
        double maxMs = maxPaintTimeNs / 1_000_000.0;

        String result = String.format("paints=%d, avg=%.3fms, min=%.3fms, max=%.3fms, rate=%.1f/sec",
            paintCount, avgMs, minMs, maxMs, paintsPerSec);

        // Clear stats
        paintCount = 0;
        totalPaintTimeNs = 0;
        minPaintTimeNs = Long.MAX_VALUE;
        maxPaintTimeNs = 0;

        return result;
    }

    protected void setupResizeListener() {
        addListener(SWT.Resize, e -> {
            updatePhysicalDimensions();
            updateScrollBars();
        });
    }

    // =========================================================================
    // Internal: Font
    // =========================================================================

    protected void measureFont() {
        if (font == null) {
            charWidth = 8;
            lineHeight = 16;
            return;
        }

        // Create temporary GC to measure
        GC gc = new GC(this);
        gc.setFont(font);

        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        try (Arena tempArena = Arena.ofConfined()) {
            MemorySegment buf = tempArena.allocate(ValueLayout.JAVA_CHAR);
            buf.set(ValueLayout.JAVA_CHAR, 0, 'M');
            GDI32.TextExtent ext = GDI32.GetTextExtentPoint32W(hdcSeg, buf, 1, tempArena);
            if (ext != null) {
                charWidth = ext.cx();
                lineHeight = ext.cy();
            }
        }

        gc.dispose();
        log.trace("Font measured: charWidth={}, lineHeight={}", charWidth, lineHeight);
    }

    // =========================================================================
    // Internal: Scrollbars
    // =========================================================================

    protected void updatePhysicalDimensions() {
        int[] rect = User32.GetClientRect(handle);
        if (rect != null) {
            physicalWidth = rect[2];
            physicalHeight = rect[3];
        }
    }

    protected void updateScrollBars() {
        if (charWidth == 0 || lineHeight == 0) return;

        updatePhysicalDimensions();

        // Content area is everything except gutter
        int viewportWidthPixels = physicalWidth - gutterWidth;

        // Calculate scroll range based on fully visible rows/columns
        // This ensures the last row/column can be fully visible when scrolled to max
        int visibleFullRows = physicalHeight / lineHeight;
        int visibleFullCols = viewportWidthPixels / charWidth;

        int maxScrollRows = Math.max(0, totalRows - visibleFullRows);
        int maxScrollCols = Math.max(0, totalColumns - visibleFullCols);

        ScrollBar hBar = getHorizontalBar();
        if (hBar != null) {
            int maxScrollPixelsH = maxScrollCols * charWidth;
            hBar.setMaximum(maxScrollPixelsH + viewportWidthPixels);
            hBar.setThumb(viewportWidthPixels);
            hBar.setPageIncrement(Math.max(charWidth, viewportWidthPixels - charWidth));
            hBar.setIncrement(charWidth);
            hBar.setSelection(scrollCol * charWidth);
        }

        ScrollBar vBar = getVerticalBar();
        if (vBar != null) {
            int maxScrollPixelsV = maxScrollRows * lineHeight;
            vBar.setMaximum(maxScrollPixelsV + physicalHeight);
            vBar.setThumb(physicalHeight);
            vBar.setPageIncrement(Math.max(lineHeight, physicalHeight - lineHeight));
            vBar.setIncrement(lineHeight);
            vBar.setSelection(scrollRow * lineHeight);
        }
    }

    protected void updateScrollBarPositions() {
        ScrollBar hBar = getHorizontalBar();
        if (hBar != null && charWidth > 0) {
            hBar.setSelection(scrollCol * charWidth);
        }

        ScrollBar vBar = getVerticalBar();
        if (vBar != null && lineHeight > 0) {
            vBar.setSelection(scrollRow * lineHeight);
        }
    }

    // =========================================================================
    // Internal: Gutter
    // =========================================================================

    protected void updateGutterWidth() {
        if (!gutterVisible || charWidth == 0) {
            gutterColumns = 0;
            gutterWidth = 0;
            return;
        }
        // Columns = digits needed for max line number + 1 space padding
        int digits = String.valueOf(totalRows).length();
        gutterColumns = digits + 1;
        gutterWidth = gutterColumns * charWidth;
    }

    protected int getGutterWidth() {
        return gutterVisible ? gutterWidth : 0;
    }

    // =========================================================================
    // Paint support
    // =========================================================================

    protected void calculateViewport() {
        if (charWidth == 0 || lineHeight == 0) return;

        // Viewport is in content coordinates (character units)
        // +1 to include partially visible row/column at the edge
        firstVisibleRow = scrollRow;
        lastVisibleRow = Math.min(scrollRow + physicalHeight / lineHeight + 1, totalRows - 1);

        firstVisibleColumn = scrollCol;
        int contentWidthPixels = physicalWidth - gutterWidth;
        lastVisibleColumn = Math.min(scrollCol + contentWidthPixels / charWidth + 1, totalColumns - 1);
    }

    protected void drawGutter(GC gc) {
        // Fill gutter background with WinAPI (avoids DPI scaling issues)
        long hdc = gc.prepareAndGetHandle(false);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        MemorySegment dcBrush = GDI32.GetStockObject(GDI32.DC_BRUSH);
        GDI32.SelectObject(hdcSeg, dcBrush);
        GDI32.SetDCBrushColor(hdcSeg, GDI32.RGB(240, 240, 240));  // Light gray

        MemorySegment nullPen = GDI32.GetStockObject(GDI32.NULL_PEN);
        GDI32.SelectObject(hdcSeg, nullPen);

        // +1 because Rectangle excludes right/bottom edge
        GDI32.Rectangle(hdcSeg, 0, 0, gutterWidth + 1, physicalHeight + 1);

        // Draw line numbers (gutter doesn't scroll horizontally)
        Color gutterFg = getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY);
        gc.setForeground(gutterFg);
        hdc = gc.prepareAndGetHandle(true);
        hdcSeg = MemorySegment.ofAddress(hdc);

        int digits = String.valueOf(totalRows).length();
        for (int row = firstVisibleRow; row <= lastVisibleRow; row++) {
            String lineNum = String.format("%" + digits + "d", row + 1);
            int screenRow = row - scrollRow;
            int y = screenRow * lineHeight;
            for (int i = 0; i < lineNum.length(); i++) {
                charBuffer.set(ValueLayout.JAVA_CHAR, 0, lineNum.charAt(i));
                GDI32.ExtTextOutW(hdcSeg, i * charWidth, y, charBuffer, 1);
            }
        }
    }

    protected void drawGrid(GC gc) {
        long hdc = gc.prepareAndGetHandle(true);
        MemorySegment hdcSeg = MemorySegment.ofAddress(hdc);

        // Set pen color (light gray)
        MemorySegment dcPen = GDI32.GetStockObject(GDI32.DC_PEN);
        GDI32.SelectObject(hdcSeg, dcPen);
        GDI32.SetDCPenColor(hdcSeg, GDI32.RGB(220, 220, 220));

        // Grid starts at gutter edge and aligns to character cells
        // With character-unit scrolling, grid is always aligned (no fractional offsets)
        int contentStartX = gutterWidth;
        int visibleCols = (physicalWidth - gutterWidth) / charWidth + 1;
        int visibleRows = physicalHeight / lineHeight + 1;

        // Vertical lines (in content area only)
        for (int col = 0; col <= visibleCols; col++) {
            int x = contentStartX + col * charWidth;
            if (x <= physicalWidth) {
                GDI32.MoveToEx(hdcSeg, x, 0);
                GDI32.LineTo(hdcSeg, x, physicalHeight);
            }
        }

        // Horizontal lines
        for (int row = 0; row <= visibleRows; row++) {
            int y = row * lineHeight;
            if (y <= physicalHeight) {
                GDI32.MoveToEx(hdcSeg, contentStartX, y);
                GDI32.LineTo(hdcSeg, physicalWidth, y);
            }
        }
    }

    // =========================================================================
    // Dispose
    // =========================================================================

    @Override
    public void dispose() {
        stopBlinkTimer();
        if (font != null && !font.isDisposed()) {
            font.dispose();
            font = null;
        }
        super.dispose();
    }

    @Override
    protected void checkSubclass() {
        // Allow subclassing
    }
}
