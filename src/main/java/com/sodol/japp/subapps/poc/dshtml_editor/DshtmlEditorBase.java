package com.sodol.japp.subapps.poc.dshtml_editor;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.DocumentBlock;
import com.sodol.japp.subapps.poc.dshtml_editor.blocks.RenderContext;
import com.sodol.japp.ui.DS_Canvas;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.ScrollBar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;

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

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** The document being edited/displayed */
    private DocumentBlock document;

    /** Current scroll position */
    private int scrollY = 0;
    private int scrollX = 0;

    /** Debug: draw boxes around each character */
    private boolean showCharBoxes = false;

    /** Caret visibility for blinking */
    private boolean caretVisible = true;

    /** Caret blink interval in milliseconds */
    private static final int CARET_BLINK_MS = 500;

    /** Caret thickness in pixels */
    private int caretThickness = 3;

    /** Scroll amount per line */
    private static final int SCROLL_INCREMENT = 40;

    public DshtmlEditorBase(Composite parent, int style, FontData defaultFont) {
        super(parent, style | SWT.V_SCROLL | SWT.H_SCROLL, DS_Canvas.logicalFontDataFromFontData(defaultFont));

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

        // Keyboard handling (caret navigation)
        addListener(SWT.KeyDown, this::handleKeyDown);

        // Mouse handling (caret positioning and drag selection)
        addListener(SWT.MouseDown, this::handleMouseDown);
        addListener(SWT.MouseMove, this::handleMouseMove);
        addListener(SWT.MouseUp, this::handleMouseUp);

        // Setup caret blink timer
        setupCaretBlink();
    }

    /**
     * Setup caret blink timer.
     */
    private void setupCaretBlink() {
        Runnable blinkRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isDisposed()) {
                    caretVisible = !caretVisible;
                    redraw();
                    getDisplay().timerExec(CARET_BLINK_MS, this);
                }
            }
        };
        getDisplay().timerExec(CARET_BLINK_MS, blinkRunnable);
    }

    /**
     * Reset caret blink - show caret immediately (called on any caret movement).
     */
    private void resetCaretBlink() {
        caretVisible = true;
        redraw();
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
        if (document == null) return;

        boolean ctrl = (e.stateMask & SWT.CTRL) != 0;
        boolean shift = (e.stateMask & SWT.SHIFT) != 0;

        switch (e.keyCode) {
            // Page scrolling (no caret movement)
            case SWT.PAGE_UP -> setScrollY(scrollY - getCanvasHeight());
            case SWT.PAGE_DOWN -> setScrollY(scrollY + getCanvasHeight());

            // Undo/Redo
            case 'z', 'Z' -> {
                if (ctrl && !shift) {
                    // Ctrl+Z = Undo
                    if (document.undo()) {
                        resetCaretBlink();
                        ensureCaretVisible();
                        redraw();
                    }
                } else if (ctrl && shift) {
                    // Ctrl+Shift+Z = Redo
                    if (document.redo()) {
                        resetCaretBlink();
                        ensureCaretVisible();
                        redraw();
                    }
                }
            }
            case 'y', 'Y' -> {
                if (ctrl) {
                    // Ctrl+Y = Redo
                    if (document.redo()) {
                        resetCaretBlink();
                        ensureCaretVisible();
                        redraw();
                    }
                }
            }

            // Bold
            case 'b', 'B' -> {
                if (ctrl) {
                    // Ctrl+B = Toggle Bold
                    if (document.toggleBoldOnSelection()) {
                        resetCaretBlink();
                        ensureCaretVisible();
                        redraw();
                    }
                }
            }

            // Caret navigation (with optional selection)
            case SWT.ARROW_LEFT -> {
                if (shift) {
                    document.setAnchorAtCaret();
                } else {
                    document.clearSelection();
                }
                document.moveCaretLeft();
                resetCaretBlink();
                ensureCaretVisible();
            }
            case SWT.ARROW_RIGHT -> {
                if (shift) {
                    document.setAnchorAtCaret();
                } else {
                    document.clearSelection();
                }
                document.moveCaretRight();
                resetCaretBlink();
                ensureCaretVisible();
            }
            case SWT.ARROW_UP -> {
                if (shift) {
                    document.setAnchorAtCaret();
                } else {
                    document.clearSelection();
                }
                document.moveCaretUp();
                resetCaretBlink();
                ensureCaretVisible();
            }
            case SWT.ARROW_DOWN -> {
                if (shift) {
                    document.setAnchorAtCaret();
                } else {
                    document.clearSelection();
                }
                document.moveCaretDown();
                resetCaretBlink();
                ensureCaretVisible();
            }
            case SWT.HOME -> {
                if (shift) {
                    document.setAnchorAtCaret();
                } else {
                    document.clearSelection();
                }
                if (ctrl) {
                    document.moveCaretToDocumentStart();
                } else {
                    document.moveCaretToLineStart();
                }
                resetCaretBlink();
                ensureCaretVisible();
            }
            case SWT.END -> {
                if (shift) {
                    document.setAnchorAtCaret();
                } else {
                    document.clearSelection();
                }
                if (ctrl) {
                    document.moveCaretToDocumentEnd();
                } else {
                    document.moveCaretToLineEnd();
                }
                resetCaretBlink();
                ensureCaretVisible();
            }

            // Editing: Backspace
            case SWT.BS -> {
                try {
                    if (document.deleteCharBeforeCaret()) {
                        resetCaretBlink();
                        ensureCaretVisible();
                        redraw();
                    }
                } catch (Exception ex) {
                    log.error("Error deleting character before caret", ex);
                }
            }

            // Editing: Delete
            case SWT.DEL -> {
                try {
                    if (document.deleteCharAfterCaret()) {
                        resetCaretBlink();
                        ensureCaretVisible();
                        redraw();
                    }
                } catch (Exception ex) {
                    log.error("Error deleting character after caret", ex);
                }
            }

            // Printable characters
            default -> {
                if (e.character >= 32 && e.character < 127) {
                    try {
                        if (document.insertCharAtCaret(e.character)) {
                            resetCaretBlink();
                            ensureCaretVisible();
                            redraw();
                        }
                    } catch (Exception ex) {
                        log.error("Error inserting character '{}' at caret", e.character, ex);
                    }
                }
            }
        }
    }

    /** Flag for mouse drag selection */
    private boolean isDragging = false;

    /**
     * Handle mouse click - position caret at click location.
     * With Shift: extend selection. Without: start potential drag.
     */
    private void handleMouseDown(Event e) {
        if (document == null) return;

        boolean shift = (e.stateMask & SWT.SHIFT) != 0;

        // Get physical cursor position (avoids SWT DPI scaling issues)
        int[] screenPos = User32.GetPhysicalCursorPos();
        if (screenPos == null) return;

        // Convert screen coords to client (window) coords
        int[] clientPos = User32.ScreenToClient(handle, screenPos[0], screenPos[1]);
        if (clientPos == null) return;

        // Convert client coords to document coords (add scroll offset)
        int docX = clientPos[0] + scrollX;
        int docY = clientPos[1] + scrollY;

        if (shift) {
            // Shift+click: extend selection from current caret to click position
            document.setAnchorAtCaret();
            document.setCaretFromDocumentPosition(docX, docY);
        } else {
            // Normal click: clear selection, start potential drag
            document.clearSelection();
            document.setAnchorAtCaret();  // Set anchor for potential drag
            document.setCaretFromDocumentPosition(docX, docY);
            // Re-set anchor at new position for drag
            document.clearSelection();
            document.setAnchorAtCaret();
            isDragging = true;
        }

        resetCaretBlink();
        setFocus();  // Ensure keyboard focus
    }

    /**
     * Handle mouse move - extend selection during drag.
     */
    private void handleMouseMove(Event e) {
        if (document == null || !isDragging) return;

        // Get physical cursor position
        int[] screenPos = User32.GetPhysicalCursorPos();
        if (screenPos == null) return;

        int[] clientPos = User32.ScreenToClient(handle, screenPos[0], screenPos[1]);
        if (clientPos == null) return;

        int docX = clientPos[0] + scrollX;
        int docY = clientPos[1] + scrollY;

        document.setCaretFromDocumentPosition(docX, docY);
        resetCaretBlink();
        redraw();
    }

    /**
     * Handle mouse up - end drag selection.
     */
    private void handleMouseUp(Event e) {
        if (isDragging) {
            isDragging = false;
            // If anchor equals caret (no actual selection), clear selection
            if (document != null) {
                DocumentBlock.SelectionRange sel = document.getSelectionRange();
                if (sel != null && sel.isEmpty()) {
                    document.clearSelection();
                }
            }
        }
    }

    /**
     * Scroll to ensure caret is visible.
     */
    private void ensureCaretVisible() {
        if (document == null) return;

        DocumentBlock.CaretPosition pos = document.getCaretScreenPosition();
        if (pos == null) return;

        int caretY = pos.y();
        int caretHeight = pos.height();
        int viewHeight = getCanvasHeight();

        // Vertical scrolling
        if (caretY < scrollY) {
            setScrollY(caretY);
        } else if (caretY + caretHeight > scrollY + viewHeight) {
            setScrollY(caretY + caretHeight - viewHeight);
        }

        // Horizontal scrolling
        int caretX = pos.x();
        int viewWidth = getCanvasWidth();
        if (caretX < scrollX) {
            setScrollX(caretX - 20);  // Small margin
        } else if (caretX > scrollX + viewWidth - 20) {
            setScrollX(caretX - viewWidth + 40);
        }
    }

    @Override
    public void paint() {
        super.paint();  // Fill background

        if (document == null) {
            return;
        }

        // Draw selection highlight behind text
        drawSelectionHighlight();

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

        // Draw caret on top of everything
        drawCaret();
    }

    /**
     * Draw selection highlight rectangles behind text.
     */
    private void drawSelectionHighlight() {
        if (document == null) return;

        List<DocumentBlock.SelectionRect> rects = document.getSelectionRects();
        if (rects.isEmpty()) return;

        int highlightColor = GDI32.RGB(173, 214, 255);  // Light blue

        for (DocumentBlock.SelectionRect rect : rects) {
            int x = rect.x() - scrollX;
            int y = rect.y() - scrollY;
            fillRect(x, y, rect.width(), rect.height(), highlightColor);
        }
    }

    /**
     * Draw the caret (blinking cursor).
     */
    private void drawCaret() {
        if (document == null) return;

        DocumentBlock.CaretPosition pos = document.getCaretScreenPosition();
        if (pos == null) return;

        if (caretVisible) {
            int x = pos.x() - scrollX;
            int y = pos.y() - scrollY;
            int height = pos.height();

            // Draw caret as filled rectangle with configurable thickness
            int caretColor = GDI32.RGB(0, 0, 0);
            fillRect(x, y, caretThickness, height, caretColor);
        }
    }

    /**
     * Set caret thickness in pixels.
     */
    public void setCaretThickness(int thickness) {
        this.caretThickness = thickness;
        redraw();
    }

    /**
     * Get current caret thickness.
     */
    public int getCaretThickness() {
        return caretThickness;
    }
}
