package com.sodol.japp.subapps.poc.dshtml_editor;

import com.sodol.japp.subapps.poc.dshtml_editor.blocks.DocumentBlock;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.RenderContext;
import com.sodol.japp.ui.DS_Canvas;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.ScrollBar;

/**
 * DSHTML Editor component.
 *
 * <p>This is a BUSINESS COMPONENT, not just a drawing surface.
 * Extends DS_Canvas to be a proper SWT widget (Control/Scrollable/Canvas)
 * with scrollbars, keyboard handling, and paint capabilities.
 *
 * <p><b>Owns:</b>
 * <ul>
 *   <li>Reference to DocumentBlock (the document)</li>
 *   <li>Scroll state (scrollX, scrollY)</li>
 *   <li>Debug flags (showCharBoxes)</li>
 * </ul>
 *
 * <p><b>Does:</b>
 * <ul>
 *   <li>In paint(): delegates to document.render(ctx) for block traversal</li>
 *   <li>Blocks draw their own borders and content from pre-computed data</li>
 *   <li>Handles scrollbars, keyboard navigation</li>
 * </ul>
 *
 * <p>The document produces List&lt;Line&gt; during layout. Rendering traverses
 * the block tree; each block draws its borders + content (no computation).
 */
public class DshtmlEditorBase extends DS_Canvas {

    /** The document being edited/displayed */
    private DocumentBlock document;

    /** Current scroll position */
    private int scrollY = 0;
    private int scrollX = 0;

    /** Debug: draw boxes around each character */
    private boolean showCharBoxes = false;

    /** Scroll amount per line */
    private static final int SCROLL_INCREMENT = 40;

    public DshtmlEditorBase(Composite parent, int style, FontData defaultFont) {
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
     * Set the document to display/edit.
     */
    public void setDocument(DocumentBlock document) {
        this.document = document;
        this.scrollX = 0;
        this.scrollY = 0;
        updateScrollbars();
        redraw();
    }

    /**
     * Get the current document.
     */
    public DocumentBlock getDocument() {
        return document;
    }

    /**
     * Set whether to show character box debug borders.
     */
    public void setShowCharBoxes(boolean show) {
        this.showCharBoxes = show;
        redraw();
    }

    /**
     * Check if character boxes are being shown.
     */
    public boolean isShowCharBoxes() {
        return showCharBoxes;
    }

    /**
     * Get current horizontal scroll offset.
     */
    public int getScrollX() {
        return scrollX;
    }

    /**
     * Get current vertical scroll offset.
     */
    public int getScrollY() {
        return scrollY;
    }

    /**
     * Set vertical scroll position.
     */
    public void setScrollY(int scrollY) {
        int docHeight = document != null ? document.getHeight() : 0;
        int maxScroll = Math.max(0, docHeight - getCanvasHeight());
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
        int docWidth = document != null ? document.getWidth() : 0;
        int maxScroll = Math.max(0, docWidth - getCanvasWidth());
        this.scrollX = Math.max(0, Math.min(scrollX, maxScroll));
        ScrollBar hBar = getHorizontalBar();
        if (hBar != null) {
            hBar.setSelection(this.scrollX);
        }
        redraw();
    }

    /**
     * Update scrollbar ranges based on document and canvas size.
     */
    private void updateScrollbars() {
        int canvasWidth = getCanvasWidth();
        int canvasHeight = getCanvasHeight();
        int docWidth = document != null ? document.getWidth() : 0;
        int docHeight = document != null ? document.getHeight() : 0;

        ScrollBar vBar = getVerticalBar();
        if (vBar != null) {
            vBar.setMaximum(Math.max(0, docHeight));
            vBar.setThumb(canvasHeight);
            vBar.setIncrement(SCROLL_INCREMENT);
            vBar.setPageIncrement(canvasHeight);
            vBar.setSelection(scrollY);
        }

        ScrollBar hBar = getHorizontalBar();
        if (hBar != null) {
            hBar.setMaximum(Math.max(0, docWidth));
            hBar.setThumb(canvasWidth);
            hBar.setIncrement(SCROLL_INCREMENT);
            hBar.setPageIncrement(canvasWidth);
            hBar.setSelection(scrollX);
        }
    }

    private void handleKeyDown(Event e) {
        int docHeight = document != null ? document.getHeight() : 0;
        switch (e.keyCode) {
            case SWT.PAGE_UP -> setScrollY(scrollY - getCanvasHeight());
            case SWT.PAGE_DOWN -> setScrollY(scrollY + getCanvasHeight());
            case SWT.HOME -> setScrollY(0);
            case SWT.END -> setScrollY(docHeight);
            case SWT.ARROW_UP -> setScrollY(scrollY - SCROLL_INCREMENT);
            case SWT.ARROW_DOWN -> setScrollY(scrollY + SCROLL_INCREMENT);
            case SWT.ARROW_LEFT -> setScrollX(scrollX - SCROLL_INCREMENT);
            case SWT.ARROW_RIGHT -> setScrollX(scrollX + SCROLL_INCREMENT);
        }
    }

    @Override
    protected void paint() {
        super.paint();  // Fill background

        if (document == null) {
            return;
        }

        // Create render context with canonical lines and delegate to document
        // Blocks traverse the tree, draw their borders + content from pre-computed data
        boolean showBlockBorders = document.isShowBorders();
        RenderContext ctx = new RenderContext(
                this,
                document.getCanonicalLines(),
                showBlockBorders,
                showCharBoxes,
                scrollX,
                scrollY
        );
        document.render(ctx);
    }
}
