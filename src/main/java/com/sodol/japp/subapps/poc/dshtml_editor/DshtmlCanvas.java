package com.sodol.japp.subapps.poc.dshtml_editor;

import com.sodol.japp.ui.DS_Canvas;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.ScrollBar;

import java.util.ArrayList;
import java.util.List;

/**
 * Canvas that renders laid-out DSHTML content.
 * Uses native SWT scrollbar for vertical scrolling.
 */
public class DshtmlCanvas extends DS_Canvas {

    /** All lines from layout */
    private List<Line> lines = new ArrayList<>();

    /** Total document height in pixels */
    private int documentHeight = 0;

    /** Current scroll position */
    private int scrollY = 0;
    private int scrollX = 0;

    /** Document width (max line width) */
    private int documentWidth = 0;

    /** Scroll amount per line */
    private static final int SCROLL_INCREMENT = 40;

    public DshtmlCanvas(Composite parent, int style, FontData defaultFont) {
        super(parent, style | SWT.V_SCROLL | SWT.H_SCROLL, defaultFont);

        // Setup vertical scrollbar
        ScrollBar vBar = getVerticalBar();
        if (vBar != null) {
            vBar.addListener(SWT.Selection, e -> {
                scrollY = vBar.getSelection();
                redraw();
            });
        }

        // Setup horizontal scrollbar
        ScrollBar hBar = getHorizontalBar();
        if (hBar != null) {
            hBar.addListener(SWT.Selection, e -> {
                scrollX = hBar.getSelection();
                redraw();
            });
        }

        // Keyboard scrolling
        addListener(SWT.KeyDown, this::handleKeyDown);
    }

    /**
     * Set the lines to render.
     */
    public void setLines(List<Line> lines, int documentHeight) {
        this.lines = lines;
        this.documentHeight = documentHeight;
        this.scrollY = 0;
        this.scrollX = 0;

        // Calculate document width (max line width)
        this.documentWidth = 0;
        for (Line line : lines) {
            int lineWidth = line.getWidth();
            if (lineWidth > documentWidth) {
                documentWidth = lineWidth;
            }
        }

        updateScrollbars();
        redraw();
    }

    /**
     * Update scrollbar ranges based on document and canvas size.
     */
    private void updateScrollbars() {
        int canvasWidth = getCanvasWidth();
        int canvasHeight = getCanvasHeight();

        ScrollBar vBar = getVerticalBar();
        if (vBar != null) {
            vBar.setMaximum(Math.max(0, documentHeight));
            vBar.setThumb(canvasHeight);
            vBar.setIncrement(SCROLL_INCREMENT);
            vBar.setPageIncrement(canvasHeight);
            vBar.setSelection(scrollY);
        }

        ScrollBar hBar = getHorizontalBar();
        if (hBar != null) {
            hBar.setMaximum(Math.max(0, documentWidth));
            hBar.setThumb(canvasWidth);
            hBar.setIncrement(SCROLL_INCREMENT);
            hBar.setPageIncrement(canvasWidth);
            hBar.setSelection(scrollX);
        }
    }

    /**
     * Get current scroll position.
     */
    public int getScrollY() {
        return scrollY;
    }

    /**
     * Set vertical scroll position.
     */
    public void setScrollY(int scrollY) {
        int maxScroll = Math.max(0, documentHeight - getCanvasHeight());
        this.scrollY = Math.max(0, Math.min(scrollY, maxScroll));
        ScrollBar vBar = getVerticalBar();
        if (vBar != null) {
            vBar.setSelection(this.scrollY);
        }
        redraw();
    }

    /**
     * Set horizontal scroll position.
     */
    public void setScrollX(int scrollX) {
        int maxScroll = Math.max(0, documentWidth - getCanvasWidth());
        this.scrollX = Math.max(0, Math.min(scrollX, maxScroll));
        ScrollBar hBar = getHorizontalBar();
        if (hBar != null) {
            hBar.setSelection(this.scrollX);
        }
        redraw();
    }

    private void handleKeyDown(Event e) {
        switch (e.keyCode) {
            case SWT.PAGE_UP -> setScrollY(scrollY - getCanvasHeight());
            case SWT.PAGE_DOWN -> setScrollY(scrollY + getCanvasHeight());
            case SWT.HOME -> setScrollY(0);
            case SWT.END -> setScrollY(documentHeight);
            case SWT.ARROW_UP -> setScrollY(scrollY - SCROLL_INCREMENT);
            case SWT.ARROW_DOWN -> setScrollY(scrollY + SCROLL_INCREMENT);
            case SWT.ARROW_LEFT -> setScrollX(scrollX - SCROLL_INCREMENT);
            case SWT.ARROW_RIGHT -> setScrollX(scrollX + SCROLL_INCREMENT);
        }
    }

    @Override
    protected void paint() {
        super.paint();  // Fill background

        if (lines.isEmpty()) {
            return;
        }

        int canvasHeight = getCanvasHeight();

        // Find visible lines
        int viewTop = scrollY;
        int viewBottom = scrollY + canvasHeight;

        setTextColor(0, 0, 0);  // Default text color

        for (Line line : lines) {
            // Check if line is visible
            int lineTop = line.y;
            int lineBottom = line.y + line.height;

            if (lineBottom < viewTop) {
                // Above viewport
                continue;
            }
            if (lineTop > viewBottom) {
                // Below viewport - we can stop
                break;
            }

            // Render this line
            int baseline = line.getBaseline() - scrollY;

            for (Char c : line.chars) {
                setFont(c.font);
                drawChar(c.x - scrollX, baseline, c.codepoint);
            }
        }
    }
}
