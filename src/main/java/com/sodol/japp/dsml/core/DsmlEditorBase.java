package com.sodol.japp.dsml.core;

import com.sodol.infra.windows.KeyboardHook;
import com.sodol.infra.windows.User32;
import com.sodol.japp.ui.Colors;
import com.sodol.japp.ui.DS_Canvas;
import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.HTMLTransfer;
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

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.sodol.japp.core.Globals;

import com.sodol.japp.dsml.core.cascading_text_style.CTS_Field_Enum;
import com.sodol.japp.dsml.dsml_parser.DSML_Parser;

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
    private DsmlGenericDocument document;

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

    /**
     * Backup timer interval in milliseconds.
     */
    private static final int BACKUP_INTERVAL_MS = 10_000;

    /**
     * Backup directory path.
     */
    private static final Path BACKUP_DIR = Path.of("data_runtime/dsml_editor_backup");

    protected boolean invalid = false;

    protected boolean doHighlightCharBox = false;

    protected boolean useCaret = true;
    protected boolean isCaretBlinkEnabled = false;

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

    private boolean isMouseSelectionMode;

    /**
     * Callback fired after content changes and recalc completes.
     * Frame classes use this to mark dirty state.
     */
    private Runnable onContentChanged;

    /**
     * Callback fired when focusedSoftPar changes.
     * Used by properties frame to update display.
     */
    private Runnable onSelectionChanged;

    /**
     * Tracks last focusedSoftPar to detect selection changes.
     */
    private SoftPar lastFocusedSoftPar;

    /**
     * Last backup HTML content for change detection.
     */
    private String lastBackupHtml = null;

    /**
     * Supplier for backup filename. Returns null if unnamed/disabled.
     */
    private Supplier<String> backupNameSupplier = null;

    /**
     * Whether the backup timer is currently active.
     */
    private boolean backupTimerActive = false;

    /**
     * Backup timer runnable. Stored as field to allow cancellation via timerExec(-1, runnable).
     */
    private Runnable backupRunnable = null;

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
            copyItem.setEnabled(document != null && document.selectionRange != null);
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

    // ── Backup timer ─────────────────────────────────────────────

    /**
     * Start periodic backup timer (called on focus in).
     */
    private void startBackupTimer() {
        if (backupTimerActive) return;
        backupTimerActive = true;
        backupRunnable = this::performBackupIfNeeded;
        scheduleBackup();
    }

    /**
     * Stop periodic backup timer (called on focus out).
     */
    private void stopBackupTimer() {
        backupTimerActive = false;
        if (backupRunnable != null) {
            getDisplay().timerExec(-1, backupRunnable);  // Cancel pending timer
            backupRunnable = null;
        }
    }

    private void scheduleBackup() {
        if (!backupTimerActive || isDisposed() || backupRunnable == null) return;
        getDisplay().timerExec(BACKUP_INTERVAL_MS, backupRunnable);
    }

    /**
     * Check if content changed and save backup if needed.
     */
    private void performBackupIfNeeded() {
        if (!backupTimerActive || isDisposed()) return;
        if (document == null) {
            scheduleBackup();
            return;
        }

        // SWT thread: only toHtml() and supplier access
        String html = document.toHtml();
        String backupName = backupNameSupplier != null ? backupNameSupplier.get() : null;

        // Offload comparison and file I/O to background thread
        CompletableFuture.runAsync(() -> {
            try {
                // Skip if unchanged
                if (html.equals(lastBackupHtml)) return;

                // Create backup directory if needed
                Files.createDirectories(BACKUP_DIR);

                // Build filename
                String timestamp = LocalDateTime.now().format(Globals.FILENAME_TIMESTAMP_FORMAT);
                String fileName;
                if (backupName != null) {
                    // Named file: keep original extension (e.g., mydoc.dsml_2026_02_08_14_30_00)
                    fileName = backupName + "_" + timestamp;
                } else {
                    // Unnamed: default .dsml extension
                    fileName = "unnamed_" + timestamp + ".dsml";
                }
                Path backupFile = BACKUP_DIR.resolve(fileName);

                // Save
                Files.writeString(backupFile, html);
                lastBackupHtml = html;

                log.trace("Backup saved: {}", backupFile);

            } catch (IOException e) {
                log.warn("Backup failed: {}", e.getMessage());
            }
        }).whenComplete((v, ex) -> {
            // Reschedule on SWT thread
            if (!isDisposed()) {
                getDisplay().asyncExec(this::scheduleBackup);
            }
        });
    }

    /**
     * Set the document to display/edit.
     */
    public void setDocument(DsmlGenericDocument document) {
        this.document = document;
        this.lastBackupHtml = null;  // Reset backup state for new document
        calcDimensions();
        document.onFocusReceived();
        redraw();

        // Sync all flag listeners to the new document's state
        for (var entry : flagListeners.entrySet()) {
            entry.getValue().accept(entry.getKey().read(document));
        }

        // Notify selection changed for new document
        lastFocusedSoftPar = document.getFocusedSoftPar();
        if (onSelectionChanged != null) {
            onSelectionChanged.run();
        }
    }

    public void moveCaretToNearestCharBox(int docX, int docY) {
        document.moveCaretToNearestCharBox(docX, docY);
        ensureCaretVisible();
        resetCaretBlink();
    }

    private void onMouseDown(Event e) {
        if (document == null) return;

        // Click-to-focus: if we don't have focus, just acquire it
        if (!isFocusControl()) {
            setFocus();
            return;
        }

        MouseInputData data = getDocMouseCoords();
        if (data == null) {
            return;
        }

        // Right-click: show block menu or generic menu
        if (e.button == 3) {
            Point cursor = getDisplay().getCursorLocation();
            Menu menu = createBlockContextMenu(cursor);
            document.onMouseRightClick(data, menu, () -> recalcIfNeeded());
            return;
        }

        document.onClickAt(data.mouseX, data.mouseY);

        recalcIfNeeded();

        this.isMouseSelectionMode = true;
        ensureCaretVisible();
        resetCaretBlink();
    }

    private void onMouseMove(Event e) {
        if (document == null || !this.isMouseSelectionMode) return;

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

        document.onDragTo(data.mouseX, data.mouseY);
        ensureCaretVisible();
        resetCaretBlink();
    }

    private void onMouseUp(Event e) {
        stopAutoScroll();
        this.isMouseSelectionMode = false;
    }

    private void onMouseDoubleClick(Event e) {
        if (document == null) return;

        MouseInputData data = getDocMouseCoords();
        if (data == null) return;

        document.onDoubleClickAt(data.mouseX, data.mouseY);
        resetCaretBlink();
        redraw();
    }

    // ── Auto-scroll during drag selection ────────────────────────

    private void startAutoScroll() {
        autoScrollActive = true;
        Runnable scrollRunnable = new Runnable() {
            @Override
            public void run() {
                if (isDisposed() || !autoScrollActive || !isMouseSelectionMode) {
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

                document.onDragTo(docX, docY);

                getDisplay().timerExec(AUTO_SCROLL_INTERVAL_MS, this);
            }
        };
        getDisplay().timerExec(AUTO_SCROLL_INTERVAL_MS, scrollRunnable);
    }

    private void stopAutoScroll() {
        autoScrollActive = false;
    }

    private void copySelectionToClipboard() {
        if (document == null || document.selectionRange == null) return;
        CopyToHtmlContext ctx = new CopyToHtmlContext(document.selectionRange);
        document.copyRangeToHtml(ctx);
        String html = ctx.sb.toString();
        if (html.isEmpty()) return;
        log.info(html);
        Clipboard clipboard = new Clipboard(getDisplay());
        clipboard.setContents(
                new Object[]{html, html},
                new Transfer[]{HTMLTransfer.getInstance(), DsmlTransfer.getInstance()}
        );
        clipboard.dispose();
    }

    private void pasteFromClipboard() {
        if (document == null) return;

        Clipboard clipboard = new Clipboard(getDisplay());

        // Check for custom DSML format first
        String dsmlHtml = (String) clipboard.getContents(DsmlTransfer.getInstance());

        if (dsmlHtml != null && !dsmlHtml.isEmpty()) {
            // Load new doc from DSML HTML
            DsmlGenericDocument sourceDoc = new DsmlGenericDocument(document.getDrawingSurface());
            DSML_Parser.parse(dsmlHtml, sourceDoc);

            // Create PasteContext
            PasteContext ctx = new PasteContext(sourceDoc, getFocusedSoftPar());

            // Pass to paste
            document.paste(ctx);

            clipboard.dispose();
            recalcIfNeeded();
            ensureCaretVisible();
            return;
        }

        // Fallback to plain text
        String text = (String) clipboard.getContents(TextTransfer.getInstance());
        clipboard.dispose();

        if (text == null || text.isEmpty()) return;

        for (char ch : text.toCharArray()) {
            Event e = new Event();
            e.character = ch;
            document.handleKeyEvent(e);
        }

        recalcIfNeeded();
        ensureCaretVisible();
    }

    private void onKeyDown(Event e) {
        if (e.keyCode == SWT.F1) {
            TypingSimulator.startDemo(getDisplay(), this::onKeyDown);
            return;
        }

        if (document != null) {

            if ((e.stateMask & SWT.CTRL) != 0 && e.keyCode == 'c') {
                copySelectionToClipboard();
                return;
            }

            if ((e.stateMask & SWT.CTRL) != 0 && e.keyCode == 'v') {
                pasteFromClipboard();
                return;
            }

            if (e.keyCode == SWT.PAGE_DOWN) {
                handlePageDown();
            } else if (e.keyCode == SWT.PAGE_UP) {
                handlePageUp();
            } else {

                document.handleKeyEvent(e);

                recalcIfNeeded();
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
        startBackupTimer();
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
        stopBackupTimer();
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
     * Sets the callback fired after content changes and recalc completes.
     */
    public void setOnContentChanged(Runnable callback) {
        this.onContentChanged = callback;
    }

    /**
     * Sets the callback fired when focusedSoftPar changes.
     */
    public void setOnSelectionChanged(Runnable callback) {
        this.onSelectionChanged = callback;
    }

    /**
     * Set the backup filename supplier. Called by frame after setDocument().
     * The supplier returns the current filename for backup naming.
     * If supplier is null or returns null, backup uses "unnamed" prefix.
     */
    public void setBackupNameSupplier(Supplier<String> supplier) {
        this.backupNameSupplier = supplier;
    }

    /**
     * If document content changed, recalculates layout, redraws, and fires callback.
     * Also checks if focusedSoftPar changed and fires selection callback.
     * Call this after any action that may have modified the document.
     */
    protected void recalcIfNeeded() {
        if (document == null) return;

        boolean flag = false;

        if (document.isContentChanged() || document.isRecalcNeeded()) {
            flag = true;
            calcDimensions();
            redraw();
            if (onContentChanged != null) {
                onContentChanged.run();
            }
        }

        SoftPar current = document.getFocusedSoftPar();
        if (current != lastFocusedSoftPar) {
            lastFocusedSoftPar = current;
            flag = true;
        }

        if (flag) {
            if (onSelectionChanged != null) {
                onSelectionChanged.run();
            }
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
     * Package-private: external code should use editor methods, not access document directly.
     */
    DsmlGenericDocument getDocument() {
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

    // ── Document operations (all mutations go through editor) ────

    /**
     * Toggle a text style on the current selection.
     */
    public boolean toggleStyleOnSelection(CTS_Field_Enum field) {
        if (document == null) return false;
        boolean changed = document.toggleStyleOnSelection(field);
        recalcIfNeeded();
        return changed;
    }

    /**
     * Set whether to highlight the character under mouse cursor.
     */
    public void setHighlightMousePosition(boolean value) {
        if (document != null) {
            document.highlightMousePosition = value;
            redraw();
        }
    }

    /**
     * Get performance statistics from the document.
     */
    public DsmlGenericDocument.DocumentPerfStats getPerfStats() {
        return document != null ? document.getPerfStats() : null;
    }

    /**
     * Save the document to a file.
     */
    public void saveToFile(Path path) throws IOException {
        if (document != null) {
            document.saveToFile(path);
        }
    }

    /**
     * Check if a document is loaded.
     */
    public boolean hasDocument() {
        return document != null;
    }

    /**
     * Get the currently focused SoftPar.
     */
    public SoftPar getFocusedSoftPar() {
        return document != null ? document.getFocusedSoftPar() : null;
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
