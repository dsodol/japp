package com.sodol.dscw.ui;

import com.sodol.dscw.*;
// FrameInstanceSettings removed
import com.sodol.dscw.subapps.terminal.*;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/**
 * Abstract base class for terminal emulator frames using Windows ConPTY.
 *
 * Extends ContentFrame for integration with the subapp framework.
 * Provides reusable "procedures" that subclasses call to build their layout:
 * - createToolbar(parent) - creates theme/font buttons
 * - createCanvas(parent) - creates terminal canvas (overridable)
 * - setupBuffer() - creates TerminalBuffer and AnsiParser
 * - connectCanvasToBuffer() - wires canvas to buffer with listeners
 * - setupDisposeHandler() - cleanup on dispose
 *
 * Subclasses must implement: getId(), getTitle(), handleCloseRequest()
 * Subclasses may override: createContent() for custom layout, createCanvas() for custom canvas
 */
public abstract class TerminalWidget extends ContentFrame {
    protected static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Shared settings ID for terminal appearance (theme, font). */
    private static final String SHARED_ID = "TerminalWidget:shared";

    protected static final String DEFAULT_SHELL = "cmd.exe";
    protected static final short DEFAULT_COLS = 120;
    protected static final short DEFAULT_ROWS = 30;
    protected static final int RENDER_INTERVAL_MS = 16;  // ~60fps
    protected static final int DEFAULT_FONT_SIZE = 10;
    protected static final int MIN_FONT_SIZE = 6;
    protected static final int MAX_FONT_SIZE = 48;

    // Toolbar
    protected Composite toolbar;
    protected Combo themeCombo;
    protected Button fontButton;

    // Terminal components
    protected TerminalCanvas canvas;
    protected Font terminalFont;
    protected ConPty conPty;
    protected Thread readerThread;
    protected volatile boolean running = false;

    // ANSI parsing
    protected TerminalBuffer terminalBuffer;
    protected AnsiParser ansiParser;
    protected Runnable renderTask;
    protected boolean renderPending = false;

    // Settings
    protected TerminalTheme currentTheme = TerminalTheme.DARK;
    protected String fontName = "Consolas";
    protected int fontSize = DEFAULT_FONT_SIZE;

    // Shell integration
    protected String currentWorkingDirectory;
    protected Consumer<String> onWorkingDirectoryChanged;

    /**
     * Create a terminal widget.
     * Uses this.getApp().getStaging() as parent via ContentFrame.
     * Subclasses should call super(owner) then let FrameManager call createContent().
     *
     * @param owner The subapp that owns this frame
     */
    protected TerminalWidget(Subapp owner) {
        super(owner);
        loadSettings();
        // Note: createContent() is called by FrameManager, not here
    }

    // =========================================================================
    // Public API - Lifecycle
    // =========================================================================

    public void start() {
        start(DEFAULT_SHELL);
    }

    public void start(String shell) {
        log.debug("start() called: running={}, conPty={}", running, conPty);

        if (running || conPty != null) {
            log.debug("Stopping existing terminal before restart");
            stop();
        }

        if (terminalBuffer != null) {
            synchronized (terminalBuffer) {
                terminalBuffer.clear();
            }
        }

        try {
            conPty = new ConPty();
            conPty.start(shell, DEFAULT_COLS, DEFAULT_ROWS);
            running = true;

            readerThread = new DSThread(this, this::readLoop, "Reader");
            readerThread.start();

            log.info("Terminal started with shell: {}", shell);

        } catch (ConPty.ConPtyException e) {
            log.error("Failed to start terminal", e);
            if (terminalBuffer != null && ansiParser != null) {
                synchronized (terminalBuffer) {
                    ansiParser.process("\r\n*** Failed to start terminal: " + e.getMessage() + " ***\r\n");
                }
                scheduleRender();
            }
        }
    }

    public void stop() {
        log.debug("stop() called: running={}, conPty={}", running, conPty);
        running = false;

        if (conPty != null) {
            conPty.close();
            conPty = null;
        }

        if (readerThread != null) {
            try {
                readerThread.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (readerThread.isAlive()) {
                log.warn("Reader thread did not exit in time");
                readerThread.interrupt();
            }
            readerThread = null;
        }

        log.info("Terminal stopped");
    }

    public boolean isRunning() {
        return running;
    }

    // =========================================================================
    // Public API - Input
    // =========================================================================

    public void write(String text) {
        if (conPty != null && running) {
            conPty.write(text);
        }
    }

    public boolean handleKey(Event e) {
        if (conPty == null || !running) return false;

        String toSend = translateKeyToAnsi(e.keyCode, e.character, e.stateMask);
        if (toSend != null) {
            conPty.write(toSend);
            return true;
        }
        return false;
    }

    // =========================================================================
    // Public API - Appearance
    // =========================================================================

    public void setTheme(TerminalTheme theme) {
        if (theme == null) return;

        this.currentTheme = theme;
        applyTheme();
        updateThemeCombo();

        if (terminalBuffer != null) {
            synchronized (terminalBuffer) {
                terminalBuffer.setTheme(currentTheme);
            }
            scheduleRender();
        }

        saveSettings();
    }

    public TerminalTheme getTheme() {
        return currentTheme;
    }

    public void setFont(String name, int size) {
        if (name == null || name.isEmpty()) {
            name = "Consolas";
        }
        if (size < MIN_FONT_SIZE) size = MIN_FONT_SIZE;
        if (size > MAX_FONT_SIZE) size = MAX_FONT_SIZE;

        this.fontName = name;
        this.fontSize = size;

        applyFont();
        updateFontButtonText();
        scheduleRender();
        saveSettings();
    }

    public String getFontName() {
        return fontName;
    }

    public int getFontSize() {
        return fontSize;
    }

    // =========================================================================
    // Public API - Scrolling
    // =========================================================================

    public void scrollToBottom() {
        if (canvas == null || canvas.isDisposed()) return;
        canvas.scrollToBottom();
    }

    public boolean isAtBottom() {
        // Canvas always auto-scrolls to bottom on new output
        return true;
    }

    protected int getVisibleLineCount() {
        if (canvas == null || canvas.isDisposed() || terminalBuffer == null) return 0;
        return terminalBuffer.getRows();
    }

    // =========================================================================
    // Public API - Shell Integration
    // =========================================================================

    public String getCurrentWorkingDirectory() {
        return currentWorkingDirectory;
    }

    public void setOnWorkingDirectoryChanged(Consumer<String> callback) {
        this.onWorkingDirectoryChanged = callback;
    }

    // =========================================================================
    // Public API - Focus
    // =========================================================================

    public void focus() {
        if (canvas != null && !canvas.isDisposed()) {
            canvas.setFocus();
        }
    }

    public void activate() {
        if (canvas == null || canvas.isDisposed()) return;

        canvas.setFocus();
        layout(true, true);
        canvas.refresh();
    }

    // =========================================================================
    // Public API - Clipboard
    // =========================================================================

    public void copy() {
        if (canvas == null || canvas.isDisposed()) return;
        canvas.copy();
    }

    public void paste() {
        if (conPty == null || !running) return;

        org.eclipse.swt.dnd.Clipboard clipboard = new org.eclipse.swt.dnd.Clipboard(getDisplay());
        try {
            String content = (String) clipboard.getContents(org.eclipse.swt.dnd.TextTransfer.getInstance());
            if (content != null && !content.isEmpty()) {
                conPty.write(content);
                log.debug("Pasted {} chars from clipboard", content.length());
            }
        } finally {
            clipboard.dispose();
        }
    }

    public void selectAll() {
        if (canvas != null && !canvas.isDisposed()) {
            canvas.selectAll();
        }
    }

    public void clear() {
        if (terminalBuffer != null) {
            synchronized (terminalBuffer) {
                terminalBuffer.clearAll();
            }
            scheduleRender();
        }
    }

    public boolean hasSelection() {
        if (canvas == null || canvas.isDisposed()) return false;
        return canvas.hasSelection();
    }

    // =========================================================================
    // Settings
    // =========================================================================

    protected void loadSettings() {
        // Persistence removed - use defaults
        // currentTheme and fontName/fontSize stay at their field defaults
    }

    protected void saveSettings() {
        // Persistence removed - no-op
    }

    // =========================================================================
    // UI Creation - Procedures
    // =========================================================================

    /**
     * Default implementation: toolbar at top, canvas below.
     * Subclasses can override for custom layouts (e.g., FarFrame adds panels).
     */
    @Override
    public void createContent() {
        GridLayout layout = new GridLayout(1, false);
        layout.marginHeight = 0;
        layout.marginWidth = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        // 1. Create toolbar in this frame
        createToolbar(this);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // 2. Create canvas in this frame
        createCanvas(this);
        canvas.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // 3. Setup buffer and parser
        setupBuffer();

        // 4. Wire canvas to buffer
        connectCanvasToBuffer();

        // 5. Setup dispose handler
        setupDisposeHandler();
    }

    /**
     * Create the toolbar with theme and font buttons.
     * Subclasses can add more buttons after calling this.
     *
     * @param parent The parent composite for the toolbar
     * @return The created toolbar composite
     */
    protected Composite createToolbar(Composite parent) {
        toolbar = new Composite(parent, SWT.NONE);
        GridLayout toolbarLayout = new GridLayout(4, false);
        toolbarLayout.marginHeight = 2;
        toolbarLayout.marginWidth = 5;
        toolbar.setLayout(toolbarLayout);

        // Terminal theme label
        Label themeLabel = new Label(toolbar, SWT.NONE);
        themeLabel.setText("Terminal:");

        // Terminal theme combo
        themeCombo = new Combo(toolbar, SWT.DROP_DOWN | SWT.READ_ONLY);
        themeCombo.setItems(new String[] { "Dark", "Light" });
        updateThemeCombo();
        themeCombo.addListener(SWT.Selection, e -> {
            int idx = themeCombo.getSelectionIndex();
            setTheme(idx == 0 ? TerminalTheme.DARK : TerminalTheme.LIGHT);
        });

        // Separator
        Label sep = new Label(toolbar, SWT.SEPARATOR | SWT.VERTICAL);
        GridData sepData = new GridData(SWT.CENTER, SWT.FILL, false, true);
        sepData.heightHint = 20;
        sep.setLayoutData(sepData);

        // Font button
        fontButton = new Button(toolbar, SWT.PUSH);
        updateFontButtonText();
        fontButton.addListener(SWT.Selection, e -> openFontDialog());

        return toolbar;
    }

    /**
     * Create the terminal canvas.
     * Override to use a different canvas class (e.g., FarTerminalCanvas).
     *
     * @param parent The parent composite for the canvas
     * @return The created canvas
     */
    protected TerminalCanvas createCanvas(Composite parent) {
        canvas = new TerminalCanvas(parent, SWT.V_SCROLL);
        return canvas;
    }

    /**
     * Create the terminal buffer and ANSI parser.
     * Call this after createCanvas().
     */
    protected void setupBuffer() {
        terminalBuffer = new TerminalBuffer(DEFAULT_COLS, DEFAULT_ROWS);
        terminalBuffer.setTheme(currentTheme);
        ansiParser = new AnsiParser(terminalBuffer);

        ansiParser.setOnWorkingDirectoryChanged(this::handleWorkingDirectoryChanged);
        ansiParser.setOnTitleChanged(title -> log.debug("Shell set title: {}", title));
    }

    /**
     * Wire the canvas to the buffer and add event listeners.
     * Call this after setupBuffer().
     */
    protected void connectCanvasToBuffer() {
        canvas.setBuffer(terminalBuffer);
        canvas.setTheme(currentTheme);
        applyFont();

        renderTask = this::renderScheduled;

        // Handle resize
        canvas.addListener(SWT.Resize, e -> handleCanvasResize());

        // Key handling
        canvas.addKeyListener(new org.eclipse.swt.events.KeyAdapter() {
            @Override
            public void keyPressed(org.eclipse.swt.events.KeyEvent e) {
                handleKeyPress(e);
            }
        });

        createContextMenu();
    }

    /**
     * Add dispose handler to stop terminal and clean up resources.
     * Call this at the end of createContent().
     */
    protected void setupDisposeHandler() {
        addDisposeListener(e -> {
            stop();
            if (terminalFont != null && !terminalFont.isDisposed()) {
                terminalFont.dispose();
            }
        });
    }

    /**
     * Handle canvas resize - update buffer and ConPTY dimensions.
     */
    protected void handleCanvasResize() {
        if (canvas == null || canvas.isDisposed()) return;
        if (terminalBuffer == null) return;

        int cellWidth = canvas.getCellWidth();
        int cellHeight = canvas.getCellHeight();
        if (cellWidth == 0 || cellHeight == 0) return;

        org.eclipse.swt.graphics.Rectangle bounds = canvas.getClientArea();
        int newCols = bounds.width / cellWidth;
        int newRows = bounds.height / cellHeight;

        if (newCols < 10) newCols = 10;
        if (newRows < 2) newRows = 2;

        int currentCols = terminalBuffer.getCols();
        int currentRows = terminalBuffer.getRows();

        if (newCols != currentCols || newRows != currentRows) {
            log.debug("Canvas resize: {}x{} -> {}x{}", currentCols, currentRows, newCols, newRows);

            synchronized (terminalBuffer) {
                terminalBuffer.resize(newCols, newRows);
            }

            // Notify ConPTY of new size
            if (conPty != null && running) {
                try {
                    conPty.resize((short) newCols, (short) newRows);
                } catch (Exception e) {
                    log.warn("Failed to resize ConPTY: {}", e.getMessage());
                }
            }

            scheduleRender();
        }
    }

    protected void createContextMenu() {
        Menu menu = new Menu(canvas);

        MenuItem copyItem = new MenuItem(menu, SWT.PUSH);
        copyItem.setText("Copy\tCtrl+C");
        copyItem.addListener(SWT.Selection, e -> copy());

        MenuItem pasteItem = new MenuItem(menu, SWT.PUSH);
        pasteItem.setText("Paste\tCtrl+V");
        pasteItem.addListener(SWT.Selection, e -> paste());

        new MenuItem(menu, SWT.SEPARATOR);

        MenuItem selectAllItem = new MenuItem(menu, SWT.PUSH);
        selectAllItem.setText("Select All\tCtrl+A");
        selectAllItem.addListener(SWT.Selection, e -> selectAll());

        new MenuItem(menu, SWT.SEPARATOR);

        MenuItem clearItem = new MenuItem(menu, SWT.PUSH);
        clearItem.setText("Clear");
        clearItem.addListener(SWT.Selection, e -> clear());

        canvas.setMenu(menu);
    }

    // =========================================================================
    // Toolbar Actions
    // =========================================================================

    protected void updateThemeCombo() {
        if (themeCombo != null && !themeCombo.isDisposed()) {
            themeCombo.select(currentTheme == TerminalTheme.DARK ? 0 : 1);
        }
    }

    protected void openFontDialog() {
        try {
            FontDialog dialog = new FontDialog(getShell());
            dialog.setText("Terminal Font");
            FontData fd = new FontData(fontName, fontSize, SWT.NORMAL);
            dialog.setFontList(new FontData[]{fd});

            FontData result = dialog.open();
            if (result != null) {
                setFont(result.getName(), result.getHeight());
            }
        } catch (Exception e) {
            log.error("Error in font dialog", e);
        }
    }

    protected void updateFontButtonText() {
        if (fontButton != null && !fontButton.isDisposed()) {
            fontButton.setText("Font: " + fontName + " " + fontSize + "pt");
        }
    }

    // =========================================================================
    // Theme and Font
    // =========================================================================

    protected void applyTheme() {
        if (canvas == null || canvas.isDisposed()) return;
        canvas.setTheme(currentTheme);
    }

    protected void applyFont() {
        if (canvas == null || canvas.isDisposed()) return;

        Display display = getDisplay();

        if (fontName == null || fontName.isEmpty()) {
            fontName = "Consolas";
        }
        if (fontSize < MIN_FONT_SIZE) {
            fontSize = DEFAULT_FONT_SIZE;
        }

        log.debug("applyFont: name='{}', size={}", fontName, fontSize);

        try {
            Font newFont = this.getApp().createFont(display, fontName, fontSize, SWT.NORMAL);

            FontData[] check = newFont.getFontData();
            if (check == null || check.length == 0) {
                log.warn("Font creation returned invalid font data, using fallback");
                newFont.dispose();
                newFont = this.getApp().createFont(display, "Consolas", DEFAULT_FONT_SIZE, SWT.NORMAL);
            }

            Font oldFont = terminalFont;
            terminalFont = newFont;
            canvas.setTerminalFont(newFont);

            if (oldFont != null && !oldFont.isDisposed() && oldFont != newFont) {
                Font toDispose = oldFont;
                display.asyncExec(() -> {
                    if (!toDispose.isDisposed()) {
                        toDispose.dispose();
                    }
                });
            }

            log.debug("Font applied successfully");

        } catch (Exception e) {
            log.error("Font application failed: {}", e.getMessage(), e);
        }
    }

    // =========================================================================
    // Key Handling
    // =========================================================================

    protected void handleKeyPress(org.eclipse.swt.events.KeyEvent e) {
        if (conPty == null || !running) return;

        boolean ctrl = (e.stateMask & SWT.CTRL) != 0;
        boolean shift = (e.stateMask & SWT.SHIFT) != 0;

        if (ctrl && (e.keyCode == 'c' || e.keyCode == 'C')) {
            if (shift) {
                copy();
                e.doit = false;
                return;
            } else {
                if (hasSelection()) {
                    copy();
                    e.doit = false;
                    return;
                }
            }
        }

        if (ctrl && (e.keyCode == 'v' || e.keyCode == 'V')) {
            paste();
            e.doit = false;
            return;
        }

        String toSend = translateKeyToAnsi(e.keyCode, e.character, e.stateMask);
        if (toSend != null) {
            conPty.write(toSend);
            e.doit = false;
        }
    }

    protected String translateKeyToAnsi(int keyCode, char character, int stateMask) {
        boolean ctrl = (stateMask & SWT.CTRL) != 0;
        boolean appMode = terminalBuffer != null && terminalBuffer.isApplicationCursorKeys();
        String csiPrefix = appMode ? "\u001bO" : "\u001b[";

        switch (keyCode) {
            case SWT.CR:
            case SWT.LF:
                return "\r";
            case SWT.BS:
                return "\b";
            case SWT.TAB:
                return "\t";
            case SWT.ESC:
                return "\u001b";
            case SWT.ARROW_UP:
                return csiPrefix + "A";
            case SWT.ARROW_DOWN:
                return csiPrefix + "B";
            case SWT.ARROW_RIGHT:
                return csiPrefix + "C";
            case SWT.ARROW_LEFT:
                return csiPrefix + "D";
            case SWT.HOME:
                return "\u001b[H";
            case SWT.END:
                return "\u001b[F";
            case SWT.PAGE_UP:
                return "\u001b[5~";
            case SWT.PAGE_DOWN:
                return "\u001b[6~";
            case SWT.INSERT:
                return "\u001b[2~";
            case SWT.DEL:
                return "\u001b[3~";
            default:
                if (ctrl) {
                    if (keyCode >= 'a' && keyCode <= 'z') {
                        return String.valueOf((char) (keyCode - 'a' + 1));
                    } else if (keyCode >= 'A' && keyCode <= 'Z') {
                        return String.valueOf((char) (keyCode - 'A' + 1));
                    }
                } else if (character != 0 && character != SWT.DEL) {
                    return String.valueOf(character);
                }
                return null;
        }
    }

    // =========================================================================
    // Read Loop
    // =========================================================================

    protected void readLoop() {
        byte[] buffer = new byte[4096];
        log.debug("Reader thread started");

        while (running && conPty != null) {
            try {
                int bytesRead = conPty.read(buffer);
                if (bytesRead < 0) {
                    log.info("Read returned -1, process may have exited");
                    processOutput("\r\n*** Process exited ***\r\n");
                    break;
                }

                if (bytesRead > 0) {
                    String output = new String(buffer, 0, bytesRead, StandardCharsets.UTF_8);
                    processOutput(output);
                }

            } catch (Exception e) {
                if (running) {
                    log.error("Error reading from terminal", e);
                }
                break;
            }
        }

        log.debug("Reader thread exiting");
        running = false;
    }

    protected void processOutput(String output) {
        if (ansiParser == null) return;

        synchronized (terminalBuffer) {
            ansiParser.process(output);
        }
        scheduleRender();
    }

    // =========================================================================
    // Rendering
    // =========================================================================

    protected void scheduleRender() {
        if (canvas == null || canvas.isDisposed()) return;

        Display display = canvas.getDisplay();
        if (display.isDisposed()) return;

        synchronized (this) {
            if (!renderPending) {
                renderPending = true;
                display.asyncExec(() -> {
                    if (!canvas.isDisposed() && !display.isDisposed()) {
                        display.timerExec(RENDER_INTERVAL_MS, renderTask);
                    } else {
                        renderPending = false;
                    }
                });
            }
        }
    }

    protected void renderScheduled() {
        renderPending = false;
        if (canvas == null || canvas.isDisposed() || terminalBuffer == null) return;
        if (!terminalBuffer.isDirty()) return;

        synchronized (terminalBuffer) {
            terminalBuffer.clearDirty();
        }

        canvas.updateScrollbar();
        canvas.scrollToBottom();
        canvas.redraw();
    }

    protected void renderImmediate() {
        if (canvas == null || canvas.isDisposed() || terminalBuffer == null) return;
        canvas.refresh();
    }

    // =========================================================================
    // Shell Integration
    // =========================================================================

    protected void handleWorkingDirectoryChanged(String path) {
        log.debug("Terminal CWD changed to: {}", path);
        this.currentWorkingDirectory = path;

        if (onWorkingDirectoryChanged != null) {
            Display display = getDisplay();
            if (display != null && !display.isDisposed()) {
                display.asyncExec(() -> {
                    if (!isDisposed()) {
                        onWorkingDirectoryChanged.accept(path);
                    }
                });
            }
        }
    }
}
