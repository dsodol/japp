package com.sodol.dscw.ui;

import com.sodol.dscw.subapps.terminal.TerminalBuffer;
import com.sodol.dscw.subapps.terminal.TerminalLine;
import com.sodol.dscw.subapps.terminal.TerminalTheme;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.*;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.ScrollBar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.HashMap;
import java.util.Map;

/**
 * Custom Canvas-based terminal renderer.
 * Renders character grid with full control over cursor and selection.
 */
public class TerminalCanvas extends Canvas {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Buffer reference (protected for subclass access)
    protected TerminalBuffer buffer;
    protected TerminalTheme theme = TerminalTheme.DARK;

    // Font and cell metrics (protected for subclass access)
    protected Font font;
    protected int cellWidth;
    protected int cellHeight;
    protected int fontBaseline;

    // Color cache (protected for subclass access)
    protected final Map<Integer, Color> colorCache = new HashMap<>();

    // Selection state (protected for subclass access)
    protected Point selectionStart;  // (col, absolute row including scrollback)
    protected Point selectionEnd;
    protected boolean selecting;

    // Scroll state (protected for subclass access)
    protected int scrollOffset;  // lines scrolled from bottom (0 = at bottom)
    protected ScrollBar vScroll;

    // Rendering state
    protected boolean rendering;

    public TerminalCanvas(Composite parent, int style) {
        super(parent, style | SWT.NO_BACKGROUND | SWT.DOUBLE_BUFFERED);

        addPaintListener(this::paint);
        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseDown(MouseEvent e) {
                handleMouseDown(e);
            }
            @Override
            public void mouseUp(MouseEvent e) {
                handleMouseUp(e);
            }
        });
        addMouseMoveListener(this::handleMouseMove);
        addMouseWheelListener(this::handleMouseWheel);

        setupScrollbar();

        addDisposeListener(e -> disposeColors());

        log.trace("TerminalCanvas created");
    }

    // =========================================================================
    // Configuration
    // =========================================================================

    public void setBuffer(TerminalBuffer buffer) {
        this.buffer = buffer;
        updateScrollbar();
        redraw();
    }

    public void setTerminalFont(Font font) {
        this.font = font;
        calculateCellSize();
        updateScrollbar();
        redraw();
    }

    public void setTheme(TerminalTheme theme) {
        this.theme = theme;
        disposeColors();
        redraw();
    }

    protected void calculateCellSize() {
        if (font == null || isDisposed()) return;

        GC gc = new GC(this);
        gc.setFont(font);
        FontMetrics fm = gc.getFontMetrics();
        cellWidth = (int) fm.getAverageCharacterWidth();
        cellHeight = fm.getHeight();
        fontBaseline = fm.getAscent() + fm.getLeading();
        gc.dispose();

        log.trace("Cell size calculated: {}x{}, baseline={}", cellWidth, cellHeight, fontBaseline);
    }

    public int getCellWidth() {
        return cellWidth;
    }

    public int getCellHeight() {
        return cellHeight;
    }

    // =========================================================================
    // Rendering
    // =========================================================================

    protected void paint(PaintEvent e) {
        if (buffer == null || font == null) return;
        if (cellWidth == 0 || cellHeight == 0) {
            calculateCellSize();
            if (cellWidth == 0 || cellHeight == 0) return;
        }

        rendering = true;
        GC gc = e.gc;
        gc.setFont(font);
        gc.setTextAntialias(SWT.ON);

        Rectangle clientArea = getClientArea();
        int cols = buffer.getCols();
        int totalLines = buffer.getTotalLines();

        // Fill background
        int bgRgb = theme.getBackground();
        gc.setBackground(getColor(bgRgb));
        gc.fillRectangle(clientArea);

        // Calculate visible row range
        int firstVisibleLine = scrollOffset;
        int visibleRows = (clientArea.height + cellHeight - 1) / cellHeight;
        int lastVisibleLine = Math.min(firstVisibleLine + visibleRows, totalLines);

        // Render each visible line
        for (int line = firstVisibleLine; line < lastVisibleLine; line++) {
            int y = (line - scrollOffset) * cellHeight;
            renderLine(gc, line, y, cols);
        }

        // Draw cursor if visible and in view
        if (buffer.isCursorVisible()) {
            int cursorLine = buffer.getCursorAbsoluteLine();
            if (cursorLine >= firstVisibleLine && cursorLine < lastVisibleLine) {
                drawCursor(gc, cursorLine - scrollOffset, buffer.getCursorCol());
            }
        }

        rendering = false;
    }

    protected void renderLine(GC gc, int absoluteLine, int y, int cols) {
        TerminalLine line = buffer.getLine(absoluteLine);
        if (line == null) return;

        char[] chars = line.getChars();
        int[] fg = line.getFgColors();
        int[] bg = line.getBgColors();
        int[] attr = line.getAttrs();

        // Render in runs of same-colored characters for efficiency
        int runStart = 0;
        int lastFg = fg[0];
        int lastBg = bg[0];
        int lastAttr = attr[0];

        for (int col = 0; col <= cols; col++) {
            boolean endRun = (col == cols) ||
                    (fg[col] != lastFg) ||
                    (bg[col] != lastBg) ||
                    (attr[col] != lastAttr);

            if (endRun && col > runStart) {
                drawRun(gc, chars, runStart, col, y, lastFg, lastBg, lastAttr, absoluteLine);
                if (col < cols) {
                    runStart = col;
                    lastFg = fg[col];
                    lastBg = bg[col];
                    lastAttr = attr[col];
                }
            }
        }
    }

    protected void drawRun(GC gc, char[] chars, int startCol, int endCol, int y,
                           int fgIndex, int bgIndex, int attr, int absoluteLine) {
        int x = startCol * cellWidth;
        int width = (endCol - startCol) * cellWidth;

        // Handle reverse video
        if ((attr & 32) != 0) {
            int temp = fgIndex;
            fgIndex = bgIndex;
            bgIndex = temp;
        }

        int fgRgb = buffer.getColorRgb(fgIndex);
        int bgRgb = buffer.getColorRgb(bgIndex);

        // Check if selected
        if (isSelected(startCol, absoluteLine) || isSelected(endCol - 1, absoluteLine)) {
            // Invert colors for selection
            int temp = fgRgb;
            fgRgb = bgRgb;
            bgRgb = temp;
        }

        // Draw background
        gc.setBackground(getColor(bgRgb));
        gc.fillRectangle(x, y, width, cellHeight);

        // Draw text
        gc.setForeground(getColor(fgRgb));
        String text = new String(chars, startCol, endCol - startCol);
        gc.drawString(text, x, y, true);

        // Handle underline
        if ((attr & 8) != 0) {
            int underlineY = y + cellHeight - 2;
            gc.drawLine(x, underlineY, x + width, underlineY);
        }

        // Handle strikethrough
        if ((attr & 128) != 0) {
            int strikeY = y + cellHeight / 2;
            gc.drawLine(x, strikeY, x + width, strikeY);
        }
    }

    protected void drawCursor(GC gc, int row, int col) {
        int x = col * cellWidth;
        int y = row * cellHeight;

        // Block cursor with inverted colors
        int bgRgb = theme.getBackground();
        int fgRgb = theme.getForeground();

        gc.setBackground(getColor(fgRgb));  // Cursor is foreground color
        gc.fillRectangle(x, y, cellWidth, cellHeight);

        // Draw character on cursor with background color
        char c = buffer.getCharAt(buffer.getCursorRow(), col);
        gc.setForeground(getColor(bgRgb));
        gc.drawString(String.valueOf(c), x, y, true);
    }

    // =========================================================================
    // Selection
    // =========================================================================

    protected void handleMouseDown(MouseEvent e) {
        if (e.button == 1) {
            setFocus();
            Point cell = pixelToCell(e.x, e.y);
            selectionStart = cell;
            selectionEnd = cell;
            selecting = true;
            redraw();
        }
    }

    protected void handleMouseUp(MouseEvent e) {
        if (e.button == 1) {
            selecting = false;
        }
    }

    protected void handleMouseMove(MouseEvent e) {
        if (selecting && (e.stateMask & SWT.BUTTON1) != 0) {
            Point cell = pixelToCell(e.x, e.y);
            if (!cell.equals(selectionEnd)) {
                selectionEnd = cell;
                redraw();
            }
        }
    }

    protected Point pixelToCell(int x, int y) {
        if (buffer == null || cellWidth == 0 || cellHeight == 0) {
            return new Point(0, 0);
        }
        int col = Math.max(0, Math.min(x / cellWidth, buffer.getCols() - 1));
        int row = y / cellHeight + scrollOffset;
        int totalLines = buffer.getTotalLines();
        row = Math.max(0, Math.min(row, totalLines - 1));
        return new Point(col, row);
    }

    protected boolean isSelected(int col, int absoluteLine) {
        if (selectionStart == null || selectionEnd == null) return false;

        // Normalize selection (start before end)
        int startLine = Math.min(selectionStart.y, selectionEnd.y);
        int endLine = Math.max(selectionStart.y, selectionEnd.y);
        int startCol, endCol;

        if (selectionStart.y < selectionEnd.y ||
                (selectionStart.y == selectionEnd.y && selectionStart.x <= selectionEnd.x)) {
            startCol = selectionStart.x;
            endCol = selectionEnd.x;
        } else {
            startCol = selectionEnd.x;
            endCol = selectionStart.x;
        }

        if (absoluteLine < startLine || absoluteLine > endLine) return false;

        if (startLine == endLine) {
            // Single line selection
            return col >= startCol && col <= endCol;
        } else if (absoluteLine == startLine) {
            // First line of multi-line selection
            return col >= startCol;
        } else if (absoluteLine == endLine) {
            // Last line of multi-line selection
            return col <= endCol;
        } else {
            // Middle lines are fully selected
            return true;
        }
    }

    public String getSelectedText() {
        if (buffer == null || selectionStart == null || selectionEnd == null) {
            return "";
        }

        // Normalize selection
        int startLine, endLine, startCol, endCol;
        if (selectionStart.y < selectionEnd.y ||
                (selectionStart.y == selectionEnd.y && selectionStart.x <= selectionEnd.x)) {
            startLine = selectionStart.y;
            startCol = selectionStart.x;
            endLine = selectionEnd.y;
            endCol = selectionEnd.x;
        } else {
            startLine = selectionEnd.y;
            startCol = selectionEnd.x;
            endLine = selectionStart.y;
            endCol = selectionStart.x;
        }

        StringBuilder sb = new StringBuilder();
        int cols = buffer.getCols();

        for (int lineIndex = startLine; lineIndex <= endLine; lineIndex++) {
            TerminalLine line = buffer.getLine(lineIndex);
            if (line == null) continue;

            char[] chars = line.getChars();
            int lineStartCol = (lineIndex == startLine) ? startCol : 0;
            int lineEndCol = (lineIndex == endLine) ? endCol : cols - 1;

            // Trim trailing spaces
            while (lineEndCol >= lineStartCol && chars[lineEndCol] == ' ') {
                lineEndCol--;
            }

            if (lineEndCol >= lineStartCol) {
                sb.append(chars, lineStartCol, lineEndCol - lineStartCol + 1);
            }

            if (lineIndex < endLine) {
                sb.append('\n');
            }
        }

        return sb.toString();
    }

    public void clearSelection() {
        selectionStart = null;
        selectionEnd = null;
        redraw();
    }

    public boolean hasSelection() {
        return selectionStart != null && selectionEnd != null &&
                !(selectionStart.x == selectionEnd.x && selectionStart.y == selectionEnd.y);
    }

    public void selectAll() {
        if (buffer == null) return;
        selectionStart = new Point(0, 0);
        selectionEnd = new Point(buffer.getCols() - 1, buffer.getTotalLines() - 1);
        redraw();
    }

    public void copy() {
        String text = getSelectedText();
        if (text.isEmpty()) return;

        Clipboard clipboard = new Clipboard(getDisplay());
        clipboard.setContents(new Object[]{text}, new Transfer[]{TextTransfer.getInstance()});
        clipboard.dispose();
    }

    // =========================================================================
    // Scrolling
    // =========================================================================

    protected void setupScrollbar() {
        vScroll = getVerticalBar();
        if (vScroll != null) {
            vScroll.addListener(SWT.Selection, e -> {
                int newOffset = vScroll.getSelection();
                if (newOffset != scrollOffset) {
                    scrollOffset = newOffset;
                    redraw();
                }
            });
        }
    }

    public void updateScrollbar() {
        if (vScroll == null || buffer == null || isDisposed()) return;

        int totalLines = buffer.getTotalLines();
        int visibleLines = cellHeight > 0 ? getClientArea().height / cellHeight : buffer.getRows();

        vScroll.setMinimum(0);
        vScroll.setMaximum(totalLines);
        vScroll.setThumb(Math.min(visibleLines, totalLines));
        vScroll.setPageIncrement(visibleLines);
        vScroll.setIncrement(1);

        // Auto-scroll to bottom if we were at bottom
        if (scrollOffset >= totalLines - visibleLines - 1) {
            scrollOffset = Math.max(0, totalLines - visibleLines);
            vScroll.setSelection(scrollOffset);
        }
    }

    public void scrollToBottom() {
        if (buffer == null || vScroll == null || cellHeight == 0) return;

        int totalLines = buffer.getTotalLines();
        int visibleLines = getClientArea().height / cellHeight;
        scrollOffset = Math.max(0, totalLines - visibleLines);
        vScroll.setSelection(scrollOffset);
        redraw();
    }

    protected void handleMouseWheel(MouseEvent e) {
        if (buffer == null || cellHeight == 0) return;

        int totalLines = buffer.getTotalLines();
        int visibleLines = getClientArea().height / cellHeight;
        int maxScroll = Math.max(0, totalLines - visibleLines);

        scrollOffset = Math.max(0, Math.min(scrollOffset - e.count * 3, maxScroll));

        if (vScroll != null) {
            vScroll.setSelection(scrollOffset);
        }
        redraw();
    }

    // =========================================================================
    // Color Management
    // =========================================================================

    protected Color getColor(int rgb) {
        return colorCache.computeIfAbsent(rgb, k ->
                new Color(getDisplay(), (rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF));
    }

    protected void disposeColors() {
        for (Color color : colorCache.values()) {
            if (!color.isDisposed()) {
                color.dispose();
            }
        }
        colorCache.clear();
    }

    // =========================================================================
    // Public API
    // =========================================================================

    public void refresh() {
        if (buffer != null) {
            updateScrollbar();
            scrollToBottom();
        }
        redraw();
    }
}
