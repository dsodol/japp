package com.sodol.dscw.ui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Bottom-anchored terminal canvas for FarFrame.
 *
 * Unlike TerminalCanvas which renders content starting at the top,
 * this canvas anchors content to the bottom. When there's more visible
 * space than content, the content appears at the bottom with empty
 * space above. This keeps the command prompt at the bottom of the
 * terminal area regardless of how much vertical space is available.
 *
 * Extends TerminalCanvas and overrides only the rendering and scrolling
 * methods to implement bottom-anchoring.
 */
public class FarTerminalCanvas extends TerminalCanvas {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public FarTerminalCanvas(Composite parent, int style) {
        super(parent, style);
        log.trace("FarTerminalCanvas created (bottom-anchored)");
    }

    // =========================================================================
    // Rendering (Bottom-anchored) - Override
    // =========================================================================

    @Override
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

        // Calculate which lines are visible
        int visibleRows = clientArea.height / cellHeight;
        if (visibleRows == 0) visibleRows = 1;

        // Bottom-anchored with scrolling:
        // - scrollOffset=0 means cursor line at bottom (default view)
        // - scrollOffset>0 means scrolled up to see earlier content
        int cursorAbsLine = buffer.getCursorAbsoluteLine();
        int anchorLine = cursorAbsLine - scrollOffset;  // Line that appears at bottom of canvas

        // Render lines relative to anchor position
        for (int i = 0; i < visibleRows; i++) {
            int absLine = anchorLine - (visibleRows - 1 - i);
            if (absLine < 0 || absLine >= totalLines) continue;

            int y = i * cellHeight;
            renderLine(gc, absLine, y, cols);
        }

        // Draw cursor only if visible (scrollOffset=0 puts cursor at bottom)
        if (buffer.isCursorVisible() && scrollOffset == 0) {
            // Cursor Y must match where the cursor line was rendered: (visibleRows - 1) * cellHeight
            int cursorY = (visibleRows - 1) * cellHeight;
            drawCursorAtPixel(gc, cursorY, buffer.getCursorCol());
        }

        rendering = false;
    }

    /**
     * Draw cursor at a specific pixel Y position (for bottom-anchored rendering).
     */
    private void drawCursorAtPixel(GC gc, int y, int col) {
        int x = col * cellWidth;

        int bgRgb = theme.getBackground();
        int fgRgb = theme.getForeground();

        gc.setBackground(getColor(fgRgb));
        gc.fillRectangle(x, y, cellWidth, cellHeight);

        char c = buffer.getCharAt(buffer.getCursorRow(), col);
        gc.setForeground(getColor(bgRgb));
        gc.drawString(String.valueOf(c), x, y, true);
    }

    // =========================================================================
    // Selection - Override pixelToCell for bottom-anchored coordinates
    // =========================================================================

    @Override
    protected Point pixelToCell(int x, int y) {
        if (buffer == null || cellWidth == 0 || cellHeight == 0) {
            return new Point(0, 0);
        }

        Rectangle clientArea = getClientArea();
        int visibleRows = clientArea.height / cellHeight;
        int cursorAbsLine = buffer.getCursorAbsoluteLine();
        int totalLines = buffer.getTotalLines();

        // Match paint() logic: anchorLine at bottom, earlier lines above
        int anchorLine = cursorAbsLine - scrollOffset;
        int col = Math.max(0, Math.min(x / cellWidth, buffer.getCols() - 1));

        // Row from top of canvas → absolute line
        int rowFromTop = y / cellHeight;
        int absLine = anchorLine - (visibleRows - 1 - rowFromTop);
        absLine = Math.max(0, Math.min(absLine, totalLines - 1));

        return new Point(col, absLine);
    }

    // =========================================================================
    // Scrolling - Override for inverted scrollbar (bottom = current)
    // =========================================================================

    @Override
    protected void setupScrollbar() {
        vScroll = getVerticalBar();
        if (vScroll != null) {
            vScroll.addListener(SWT.Selection, e -> {
                int maxScroll = getMaxScroll();
                // Invert: scrollbar at bottom (selection=max) = scrollOffset=0 (show prompt)
                int newOffset = maxScroll - vScroll.getSelection();
                if (newOffset != scrollOffset) {
                    scrollOffset = Math.max(0, Math.min(newOffset, maxScroll));
                    redraw();
                }
            });
        }
    }

    protected int getMaxScroll() {
        if (buffer == null || cellHeight == 0) return 0;
        int cursorAbsLine = buffer.getCursorAbsoluteLine();
        int visibleLines = getClientArea().height / cellHeight;
        return Math.max(0, cursorAbsLine - visibleLines + 1);
    }

    @Override
    public void updateScrollbar() {
        if (vScroll == null || buffer == null || isDisposed()) return;

        int visibleLines = cellHeight > 0 ? getClientArea().height / cellHeight : buffer.getRows();
        int maxScroll = getMaxScroll();
        int totalRange = maxScroll + visibleLines;

        vScroll.setMinimum(0);
        vScroll.setMaximum(totalRange);
        vScroll.setThumb(visibleLines);
        vScroll.setPageIncrement(visibleLines);
        vScroll.setIncrement(1);

        // Clamp scrollOffset to valid range
        if (scrollOffset > maxScroll) {
            scrollOffset = maxScroll;
        }
        // Invert: scrollOffset=0 (bottom) -> selection=maxScroll (thumb at bottom)
        vScroll.setSelection(maxScroll - scrollOffset);
    }

    @Override
    public void scrollToBottom() {
        scrollOffset = 0;  // 0 = at bottom (cursor visible)
        if (vScroll != null) {
            int maxScroll = getMaxScroll();
            vScroll.setSelection(maxScroll);  // Thumb at bottom
        }
        redraw();
    }

    @Override
    protected void handleMouseWheel(MouseEvent e) {
        if (buffer == null || cellHeight == 0) return;

        int maxScroll = getMaxScroll();

        // Scroll UP (positive e.count) = increase scrollOffset = show earlier content
        scrollOffset = Math.max(0, Math.min(scrollOffset + e.count * 3, maxScroll));

        if (vScroll != null) {
            // Invert for scrollbar display
            vScroll.setSelection(maxScroll - scrollOffset);
        }
        redraw();
    }
}
