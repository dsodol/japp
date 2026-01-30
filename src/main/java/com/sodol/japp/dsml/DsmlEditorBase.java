package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.LogicalFontData;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.ScrollBar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;

/**
 * DSML Editor component.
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
public class DsmlEditorBase extends DS_Canvas {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * The document being edited/displayed
     */
    private Document document;

    /** Current scroll position */
    // should use getters
    //private int scrollY = 0;
    //private int scrollX = 0;

    /**
     * Debug: draw boxes around each character
     */
    private boolean showCharBoxes = false;

    /**
     * Caret blink interval in milliseconds
     */
    private static final int CARET_BLINK_MS = 500;

    /**
     * Scroll amount per line
     */
    private static final int SCROLL_INCREMENT = 40;

    protected boolean invalid = false;

    public DsmlEditorBase(Composite parent, int style, LogicalFontData defaultFont) {
        super(parent, style | SWT.V_SCROLL | SWT.H_SCROLL, defaultFont);
        init();
    }

    public DsmlEditorBase(Composite parent, int style, LogicalFontData defaultFont,
                           double dpiScaleX, double dpiScaleY) {
        super(parent, style | SWT.V_SCROLL | SWT.H_SCROLL, defaultFont, dpiScaleX, dpiScaleY);
        init();
    }

    private void init() {
        // Setup vertical scrollbar
        ScrollBar vBar = getVerticalBar();
        if (vBar != null) {
            vBar.addListener(SWT.Selection, e -> {
                //scrollY = vBar.getSelection();
                redraw();
            });
        }

        // Setup horizontal scrollbar
        ScrollBar hBar = getHorizontalBar();
        if (hBar != null) {
            hBar.addListener(SWT.Selection, e -> {
                //scrollX = hBar.getSelection();
                redraw();
            });
        }

        // Keyboard handling (caret navigation)
        addListener(SWT.KeyDown, e -> onKeyDown(e));

        // Focus tracking — drives hasFocusInPrinciple on Document
        addListener(SWT.FocusIn, e -> onFocusIn());
        addListener(SWT.FocusOut, e -> onFocusOut());

        // Setup caret blink timer
        setupCaretBlink();

        // Resize listener - recalculate dimensions when viewport changes
        addListener(SWT.Resize, e -> {
            calcDimensions();
        });

        updatePhysicalDimensions();
    }

    /**
     * Setup caret blink timer.
     */
    private void setupCaretBlink() {
        Runnable blinkRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isDisposed()) {
                    if (document != null) {
                        document.caretVisible = !document.caretVisible;
                    }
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
        if (document != null) {
            document.caretVisible = true;
        }
        redraw();
    }

    /**
     * Set the document to display/edit.
     */
    public void setDocument(Document document) {
        this.document = document;
        //this.scrollX = 0;
        //this.scrollY = 0;
        calcDimensions();
        document.onFocusReceived();
        redraw();
    }

    private void onKeyDown(Event e) {
        if (document != null) {
            boolean contentChanged = document.handleKeyEvent(e);
            if (contentChanged) {
                calcDimensions();
            }
            resetCaretBlink();
        }
    }

    private void onFocusIn() {
        if (document != null) {
            document.hasFocusInPrinciple = true;
        }
        redraw();
    }

    private void onFocusOut() {
        if (document != null) {
            document.hasFocusInPrinciple = false;
        }
        redraw();
    }

    /**
     * Runs the document layout cycle (calcMinWidth + calcDimensions) and updates scrollbars.
     */
    public void calcDimensions() {
        if (document != null) {
            document.calcDimensions();
            updateScrollbars();
        }
    }

    /**
     * Update scrollbar ranges based on document dimensions.
     */
    protected void updateScrollbars() {
        if (document == null) {
            return;
        }

        int viewportHeight = getPhysicalHeight();

        ScrollBar vBar = getVerticalBar();
        if (vBar != null) {
            vBar.setMaximum(document.getHeight());
            vBar.setThumb(viewportHeight);
            vBar.setPageIncrement(viewportHeight);
            vBar.setIncrement(SCROLL_INCREMENT);
        }

        if (getHorizontalBar() != null) {
            getHorizontalBar().setMaximum(document.getWidth());
            getHorizontalBar().setThumb(getPhysicalWidth());
            getHorizontalBar().setPageIncrement(getPhysicalWidth());
            getHorizontalBar().setIncrement(SCROLL_INCREMENT);

        }
    }

    /**
     * Get the current document.
     */
    public Document getDocument() {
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
     * Set vertical scroll position.
     */
    public void setScrollY(int scrollY) {
        int docHeight = document != null ? document.getHeight() : 0;
        int maxScroll = Math.max(0, docHeight - getPhysicalHeight());
        //this.scrollY = Math.max(0, Math.min(scrollY, maxScroll));
        ScrollBar vBar = getVerticalBar();
        if (vBar != null) {
            vBar.setSelection(scrollY);
        }
        redraw();
    }

    @Override
    public void paint() {
        super.paint();  // Fill background

        if (invalid) {
            return;
        }

        if (document == null) {
            return;
        }

        try {
            document.render();

            /*
            int x = 0;
            int y = 0;

            int i=0;

            CharGrid.CharGridLine line = document.charGrid.firstLine;

            while (line!=null) {
                int j=0;
                CharGrid.CharGridBox box = line.firstBox;
                while (box!=null) {
                    setFont(box.fontRef);
                    setTextColor(GDI32.RGB(0, 0, 0));
                    drawChar(x, y, box.ch);
                    x += box.getWidth();
                    box = box.getNext();
                }

                y+=line.firstBox.getHeight();

                line = line.next;
            }
*/

        } catch (Exception e) {
            log.error("Cannot paint", e);
            invalid = true;
        }

    }

}
