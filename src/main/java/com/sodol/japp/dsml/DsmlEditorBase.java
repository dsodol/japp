package com.sodol.japp.dsml;

import com.sodol.infra.windows.KeyboardHook;
import com.sodol.infra.windows.User32;
import com.sodol.japp.ui.Colors;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.ScrollBar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.EnumMap;
import java.util.function.Consumer;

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

    /**
     * Auto-scroll timer interval during drag selection outside viewport.
     * 50ms × 40px = 800 px/sec constant scroll speed.
     */
    private static final int AUTO_SCROLL_INTERVAL_MS = 50;

    protected boolean invalid = false;

    protected boolean doHighlightCharBox = false;

    protected boolean useCaret = true;
    protected boolean isCaretBlinkEnabled = false;

    /**
     * Anchor CharBox for mouse drag selection. Set on mouseDown, cleared on mouseUp.
     */
    private TextRun.CharBox mouseSelectionAnchor;

    /**
     * Whether the auto-scroll timer is currently running.
     */
    private boolean autoScrollActive = false;

    /**
     * Change listeners for editor flags, keyed by flag.
     */
    private final EnumMap<EditorFlag, Consumer<Boolean>> flagListeners = new EnumMap<>(EditorFlag.class);

    /**
     * Low-level keyboard hook for Caps Lock interception.
     * Installed when editor has focus, uninstalled when focus is lost.
     */
    private KeyboardHook capsLockHook;

    /**
     * Generic context menu (Copy etc.) — shown on right-click outside block title bars.
     */
    private Menu genericContextMenu;

    public DsmlEditorBase(Composite parent, FontStyle defaultFont) {
        super(parent, SWT.V_SCROLL | SWT.H_SCROLL, defaultFont);
        init();
    }

    public DsmlEditorBase(Composite parent, FontStyle defaultFont,
                          double dpiScaleX, double dpiScaleY) {
        super(parent, SWT.V_SCROLL | SWT.H_SCROLL, defaultFont, dpiScaleX, dpiScaleY);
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

        // Mouse: click places caret, drag selects
        addListener(SWT.MouseDown, e -> onMouseDown(e));
        addListener(SWT.MouseMove, e -> onMouseMove(e));
        addListener(SWT.MouseUp, e -> onMouseUp(e));
        addListener(SWT.MouseDoubleClick, e -> onMouseDoubleClick(e));

        // Resize listener - recalculate dimensions when viewport changes
        addListener(SWT.Resize, e -> {
            calcDimensions();
        });

        // Generic context menu (not auto-shown — we manage display manually)
        genericContextMenu = new Menu(this);

        MenuItem copyItem = new MenuItem(genericContextMenu, SWT.PUSH);
        copyItem.setText("Copy\tCtrl+C");

        genericContextMenu.addListener(SWT.Show, e -> {
            copyItem.setEnabled(document != null && document.selectionStart != null);
        });

        copyItem.addListener(SWT.Selection, e -> copySelectionToClipboard());

        // Setup low-level keyboard hook for Caps Lock interception
        capsLockHook = new KeyboardHook(getDisplay(), this::onCapsLockPressed, this::onCapsLockReleased);

        // Ensure hook is uninstalled when widget is disposed
        addListener(SWT.Dispose, e -> {
            if (capsLockHook != null) {
                capsLockHook.uninstall();
            }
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
                    if (document != null && useCaret && isCaretBlinkEnabled) {
                        document.caretVisible = !document.caretVisible;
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
        document.setOnContentChanged(() -> { calcDimensions(); redraw(); });
        //this.scrollX = 0;
        //this.scrollY = 0;
        calcDimensions();
        document.onFocusReceived();
        redraw();

        // Sync all flag listeners to the new document's state
        for (var entry : flagListeners.entrySet()) {
            entry.getValue().accept(entry.getKey().read(document));
        }
    }

    public void moveCaretToNearestCharBox(int docX, int docY) {
        document.moveCaretToNearestCharBox(docX, docY);
        ensureCaretVisible();
        resetCaretBlink();
    }

    private void onMouseDown(Event e) {
        if (document == null) return;

        MouseInputData data = getDocMouseCoords();
        if (data == null) {
            mouseSelectionAnchor = null;
            return;
        }

        // Right-click: show block menu or generic menu
        if (e.button == 3) {
            Point cursor = getDisplay().getCursorLocation();
            Menu menu = createBlockContextMenu(cursor);
            boolean blockHandled = document.onMouseRightClick(data, menu);
            if (blockHandled) {
            }
            return;
        }

        document.clearSelection();


        moveCaretToNearestCharBox(data.mouseX, data.mouseY);

        if (document.focusedSoftPar != null) {
            mouseSelectionAnchor = document.focusedSoftPar.caretBox;
        }
    }

    private void onMouseMove(Event e) {
        if (document == null || mouseSelectionAnchor == null) return;

        MouseInputData data = getDocMouseCoords();
        if (data == null) {
            // Mouse is outside viewport during drag — start auto-scroll
            if (!autoScrollActive) {
                startAutoScroll();
            }
            return;
        }

        // Mouse is inside viewport — stop auto-scroll if active
        stopAutoScroll();

        moveCaretToNearestCharBox(data.mouseX, data.mouseY);
        document.updateSelection(mouseSelectionAnchor, document.focusedSoftPar.caretBox);
        resetCaretBlink();
    }

    private void onMouseUp(Event e) {
        stopAutoScroll();
        mouseSelectionAnchor = null;
    }

    private void onMouseDoubleClick(Event e) {
        if (document == null) return;
        if (document.focusedSoftPar == null) return;

        SoftPar sp = document.focusedSoftPar;
        TextRun.CharBox caret = sp.caretBox;
        if (caret == null) return;

        SoftPar.UnbreakableSegment word = sp.findWordAt(caret);
        if (word == null) return;

        // Segment may start with a space (segments after the first). Skip it.
        TextRun.CharBox start = word.firstCharBox();
        if (start.ch == ' ') start = start.next;

        TextRun.CharBox end = word.lastCharBox().next;

        document.selectRange(start, end);
        sp.caretBox = end;
        resetCaretBlink();
        redraw();
    }

    // ── Auto-scroll during drag selection ────────────────────────

    private void startAutoScroll() {
        autoScrollActive = true;
        Runnable scrollRunnable = new Runnable() {
            @Override
            public void run() {
                if (isDisposed() || !autoScrollActive || mouseSelectionAnchor == null) {
                    autoScrollActive = false;
                    return;
                }

                MouseInputData raw = getMouseCoords();
                int viewW = getPhysicalWidth();
                int viewH = getPhysicalHeight();

                // Scroll in escape direction(s)
                if (raw.mouseY < 0) setScrollY(getScrollY() - SCROLL_INCREMENT);
                if (raw.mouseY > viewH) setScrollY(getScrollY() + SCROLL_INCREMENT);
                if (raw.mouseX < 0) setScrollX(getScrollX() - SCROLL_INCREMENT);
                if (raw.mouseX > viewW) setScrollX(getScrollX() + SCROLL_INCREMENT);

                // Clamp mouse position to viewport edge, then convert to doc coordinates
                int clampedX = Math.max(0, Math.min(raw.mouseX, viewW));
                int clampedY = Math.max(0, Math.min(raw.mouseY, viewH));
                int docX = clampedX + getScrollX();
                int docY = clampedY + getScrollY();

                moveCaretToNearestCharBox(docX, docY);

                if (document.focusedSoftPar != null && document.focusedSoftPar.caretBox != null) {
                    document.updateSelection(mouseSelectionAnchor, document.focusedSoftPar.caretBox);
                }

                getDisplay().timerExec(AUTO_SCROLL_INTERVAL_MS, this);
            }
        };
        getDisplay().timerExec(AUTO_SCROLL_INTERVAL_MS, scrollRunnable);
    }

    private void stopAutoScroll() {
        autoScrollActive = false;
    }

    private void copySelectionToClipboard() {
        if (document == null) return;
        String text = document.getSelectedText().replace("\n", "\r\n");
        if (text.isEmpty()) return;
        Clipboard clipboard = new Clipboard(getDisplay());
        clipboard.setContents(
                new Object[]{text},
                new Transfer[]{TextTransfer.getInstance()}
        );
        clipboard.dispose();
    }

    private void onKeyDown(Event e) {
        if (document != null) {

            if ((e.stateMask & SWT.CTRL) != 0 && e.keyCode == 'c') {
                copySelectionToClipboard();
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
                ensureCaretVisible();
            }

            resetCaretBlink();
        }
    }

    private void handlePageDown() {

        int oldDocX = 0;
        int oldScreenY = 0;

        SoftPar sp = document.focusedSoftPar;
        if (sp != null) {
            oldDocX = sp.caretBox.getDocX();
            oldScreenY = sp.caretBox.getDrawY();
        }

        setScrollY(getScrollY() + getPhysicalHeight());

        if (sp == null) {
            return;
        }

        int newY = sp.caretBox.getDrawY();

        if (newY > 0 && newY < getPhysicalHeight()) {
            return;
        }

        int newDocY = oldScreenY + getScrollY();

        moveCaretToNearestCharBox(oldDocX, newDocY);

    }

    private void handlePageUp() {
        int oldDocX = 0;
        int oldScreenY = 0;

        SoftPar sp = document.focusedSoftPar;
        if (sp != null) {
            oldDocX = sp.caretBox.getDocX();
            oldScreenY = sp.caretBox.getDrawY();
        }

        setScrollY(getScrollY() - getPhysicalHeight());

        if (sp == null) {
            return;
        }

        int newY = sp.caretBox.getDrawY();

        if (newY > 0 && newY < getPhysicalHeight()) {
            return;
        }

        int newDocY = oldScreenY + getScrollY();

        moveCaretToNearestCharBox(oldDocX, newDocY);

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
        // Install Caps Lock hook when editor gains focus
        if (capsLockHook != null) {
            capsLockHook.install();
        }
        redraw();
    }

    private void onFocusOut() {
        if (document != null) {
            document.hasFocusInPrinciple = false;
        }
        // Uninstall Caps Lock hook when editor loses focus
        if (capsLockHook != null) {
            capsLockPressed = false;
            capsLockHook.uninstall();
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

    // ── Generic editor flags ─────────────────────────────────────

    /**
     * Set a flag value. Applies to the document, recalculates layout, and fires the change listener.
     */
    public void setFlag(EditorFlag flag, boolean value) {
        if (document != null) {
            flag.apply(document, value);
            calcDimensions();
            redraw();
        }
        Consumer<Boolean> listener = flagListeners.get(flag);
        if (listener != null) {
            listener.accept(value);
        }
    }

    /**
     * Read a flag's current value from the document.
     */
    public boolean getFlag(EditorFlag flag) {
        return document != null && flag.read(document);
    }

    /**
     * Register a listener that fires when a flag changes.
     */
    public void onFlagChanged(EditorFlag flag, Consumer<Boolean> listener) {
        flagListeners.put(flag, listener);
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

    /**
     * Set horizontal scroll position.
     */
    public void setScrollX(int scrollX) {
        ScrollBar hBar = getHorizontalBar();
        if (hBar != null) {
            hBar.setSelection(scrollX);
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
        fillBackground(Colors.WHITE);

        //drawRect(0, 0, getPhysicalWidth(), getPhysicalHeight(), 1, GDI32.RGB(0, 0, 255));

        if (invalid) {
            return;
        }

        if (document == null) {
            return;
        }

        try {
            //drawRect(1, 1, getPhysicalWidth() - 1, getPhysicalHeight() - 1, 2, Colors.WINE_RED);

            document.render();

            if (doHighlightCharBox) {
                doHighlightCharBox = false;

                MouseInputData mouseInputData = getDocMouseCoords();

                if (mouseInputData != null) {
                    TextBlockFromDocumentPoint tb = document.pointToCharBox(mouseInputData.mouseX, mouseInputData.mouseY);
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

    // ── Block context menu ─────────────────────────────────────────

    private Menu createBlockContextMenu(Point screenLocation) {
        Menu blockMenu = new Menu(this);

        MenuItem infoItem = new MenuItem(blockMenu, SWT.PUSH);
        //infoItem.setText("Block info");

        blockMenu.addListener(SWT.Hide, e -> {
            getDisplay().asyncExec(blockMenu::dispose);
        });

        blockMenu.setLocation(screenLocation);
        return blockMenu;
    }

    private void showBlockContextMenu(Point screenLocation) {
        Menu blockMenu = new Menu(this);

        MenuItem infoItem = new MenuItem(blockMenu, SWT.PUSH);
        infoItem.setText("Block info");

        blockMenu.addListener(SWT.Hide, e -> {
            getDisplay().asyncExec(blockMenu::dispose);
        });

        blockMenu.setLocation(screenLocation);
        blockMenu.setVisible(true);
    }

    // ── Caps Lock handling ────────────────────────────────────────

    /**
     * Called when Caps Lock is pressed while this editor has focus.
     * The system-level Caps Lock toggle is suppressed.
     * Override in subclasses to implement custom behavior.
     *
     * @param stateMask SWT-compatible modifier mask (check with SWT.SHIFT, SWT.CTRL, SWT.ALT)
     */

    protected static boolean capsLockPressed = false;
    protected static boolean capsLockShift = false;

    protected void onCapsLockPressed(int stateMask) {

        if (capsLockPressed) {
            return;
        }

        boolean shift = (stateMask & SWT.SHIFT) != 0;
        boolean ctrl = (stateMask & SWT.CTRL) != 0;
        boolean alt = (stateMask & SWT.ALT) != 0;

        capsLockPressed = true;
        capsLockShift = false;

        if (shift) {
            capsLockShift = true;
            setFlag(EditorFlag.SHOW_BORDERS, !getFlag(EditorFlag.SHOW_BORDERS));
            return;
        }

        setFlag(EditorFlag.SHOW_BORDERS, true);

        //log.debug("Caps Lock pressed (modifiers: {})", stateMask);
    }

    /**
     * Called when Caps Lock is released while this editor has focus.
     * Override in subclasses to implement custom behavior.
     *
     * @param stateMask SWT-compatible modifier mask (check with SWT.SHIFT, SWT.CTRL, SWT.ALT)
     */
    protected void onCapsLockReleased(int stateMask) {

        capsLockPressed = false;

        if (!capsLockShift) {
            setFlag(EditorFlag.SHOW_BORDERS, false);
        }

        capsLockShift = false;

        //log.debug("Caps Lock released (modifiers: {})", stateMask);
    }

}
