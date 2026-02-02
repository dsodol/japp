package com.sodol.japp.dsml;

import com.sodol.infra.windows.User32;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.ScrollBar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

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

    protected boolean doHighlightCharBox = false;

    protected boolean useCaret = true;

    public DsmlEditorBase(Composite parent, int style, FontStyle defaultFont) {
        super(parent, style | SWT.V_SCROLL | SWT.H_SCROLL, defaultFont);
        init();
    }

    public DsmlEditorBase(Composite parent, int style, FontStyle defaultFont,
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

        // Mouse click: place caret at clicked position
        addListener(SWT.MouseDown, e -> onMouseDown(e));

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
                    if (useCaret) {
                        redraw();
                    }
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

    private void onMouseDown(Event e) {
        if (document == null) return;

        int[] screenPos = User32.GetPhysicalCursorPos();
        if (screenPos == null) return;

        int[] clientPos = User32.ScreenToClient(handle, screenPos[0], screenPos[1]);
        if (clientPos == null) return;

        int docX = clientPos[0] + getScrollX();
        int docY = clientPos[1] + getScrollY();

        TextBlockFromScreenPoint hit = document.pointToCharBox(docX, docY);
        if (hit != null && hit.charBox() != null) {
            SoftPar targetSp = (SoftPar) hit.textBlock();
            targetSp.caretBox = hit.charBox();
            document.focusedSoftPar = targetSp;
            resetCaretBlink();
        }
    }

    private void onKeyDown(Event e) {
        if (document != null) {

            if (e.keyCode == 32) {
                doHighlightCharBox = true;
                redraw();
                return;
            }

            if (e.keyCode == SWT.PAGE_DOWN) {
                handlePageDown();
            } else if (e.keyCode == SWT.PAGE_UP) {
                handlePageUp();
            } else {
                boolean contentChanged = document.handleKeyEvent(e);
                if (contentChanged) {
                    calcDimensions();
                }
            }
            ensureCaretVisible();
            resetCaretBlink();
        }
    }

    private void handlePageDown() {
/*
        int viewportH = getPhysicalHeight();
        int caretX = 0;
        SoftPar sp = document.focusedSoftPar;
        if (sp != null && sp.caretBox != null) {
            caretX = sp.caretBox.absoluteX;
        }

        setScrollY(getScrollY() + viewportH);

        // Place caret on new page
        int targetY = getScrollY();
        log.trace("handlePageDown: caretX={} targetY={} viewportH={}", caretX, targetY, viewportH);
        TextBlockFromScreenPoint hit = document.pointToCharBox(caretX, targetY);
        log.trace("handlePageDown: hit block={} charBox={}", hit != null ? hit.textBlock() : "null", hit != null ? hit.charBox() : "null");
        if (hit != null) {
            if (hit.charBox() != null) {
                SoftPar targetSp = (SoftPar) hit.textBlock();
                targetSp.caretBox = hit.charBox();
                document.focusedSoftPar = targetSp;
            } else {
                hit.textBlock().onFocusReceived(caretX);
            }
        }
*/
    }

    private void handlePageUp() {
/*
        int viewportH = getPhysicalHeight();
        int caretX = 0;
        SoftPar sp = document.focusedSoftPar;
        if (sp != null && sp.caretBox != null) {
            caretX = sp.caretBox.absoluteX;
        }

        setScrollY(getScrollY() - viewportH);

        // Place caret on new page
        int targetY = getScrollY();
        log.trace("handlePageUp: caretX={} targetY={} viewportH={}", caretX, targetY, viewportH);
        TextBlockFromScreenPoint hit = document.pointToCharBox(caretX, targetY);
        log.trace("handlePageUp: hit block={} charBox={}", hit != null ? hit.textBlock() : "null", hit != null ? hit.charBox() : "null");
        if (hit != null) {
            if (hit.charBox() != null) {
                SoftPar targetSp = (SoftPar) hit.textBlock();
                targetSp.caretBox = hit.charBox();
                document.focusedSoftPar = targetSp;
            } else {
                hit.textBlock().onFocusReceived(caretX);
            }
        }
*/
    }

    private void ensureCaretVisible() {

        if (document == null || document.focusedSoftPar == null) {
            return;
        }

        SoftPar sp = document.focusedSoftPar;
        if (sp.caretBox == null) {
            return;
        }

        int caretTop = sp.caretBox.getDocY();
        int caretBottom = caretTop + sp.caretBox.getPhysicalLine().height;

        int scrollY = getScrollY();
        int viewportHeight = getPhysicalHeight();

        if (caretTop < scrollY) {
            setScrollY(caretTop);
        } else if (caretBottom > scrollY + viewportHeight) {
            setScrollY(caretBottom - viewportHeight);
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
            vBar.setMaximum(document.getOuterArea().getHeight());
            vBar.setThumb(viewportHeight);
            vBar.setPageIncrement(viewportHeight);
            vBar.setIncrement(SCROLL_INCREMENT);
        }

        if (getHorizontalBar() != null) {
            getHorizontalBar().setMaximum(document.getOuterArea().getWidth());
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
        int docHeight = document != null ? document.getOuterArea().getHeight() : 0;
        int maxScroll = Math.max(0, docHeight - getPhysicalHeight());
        //this.scrollY = Math.max(0, Math.min(scrollY, maxScroll));
        ScrollBar vBar = getVerticalBar();
        if (vBar != null) {
            vBar.setSelection(scrollY);
        }
        redraw();
    }

    public MouseInputData getMouseCoords() {
        MouseInputData result = new MouseInputData();
        int[] screenPos = User32.GetPhysicalCursorPos();
        if (screenPos != null) {
            int[] clientPos = User32.ScreenToClient(handle, screenPos[0], screenPos[1]);
            if (clientPos != null) {
                int mouseX = clientPos[0];
                int mouseY = clientPos[1];
                result.mouseX = mouseX;
                result.mouseY = mouseY;
            }
        }

        return result;
    }

    public MouseInputData getDocMouseCoords() {
        MouseInputData mouseInputData = getMouseCoords();
        if (mouseInputData.mouseY < 0 || mouseInputData.mouseY > getPhysicalHeight()) {
            return null;
        }
        if (mouseInputData.mouseX < 0 || mouseInputData.mouseX > getPhysicalWidth()) {
            return null;
        }
        mouseInputData.mouseX += getScrollX();
        mouseInputData.mouseY += getScrollY();
        return mouseInputData;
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

            if (doHighlightCharBox) {
                doHighlightCharBox = false;

                MouseInputData mouseInputData = getDocMouseCoords();

                if (mouseInputData != null) {
                    TextBlockFromScreenPoint tb = document.pointToCharBox(mouseInputData.mouseX, mouseInputData.mouseY);
                    if (tb != null && tb.charBox() != null) {
                        document.highlightMouseCharBox(tb.charBox());
                    }
                }

            }


        } catch (Exception e) {
            log.error("Cannot paint", e);
            invalid = true;
        }

    }

}
