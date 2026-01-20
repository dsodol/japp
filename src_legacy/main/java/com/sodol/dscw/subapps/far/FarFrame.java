package com.sodol.dscw.subapps.far;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.subapps.defaultsubapp.DefaultSubapp;
import com.sodol.dscw.subapps.defaultsubapp.FavoritesSettings;
import com.sodol.dscw.ui.FarTerminalCanvas;
import com.sodol.dscw.ui.FavoritesProvider;
import com.sodol.dscw.ui.FilePanel;
import com.sodol.dscw.ui.TerminalCanvas;
import com.sodol.dscw.ui.TerminalWidget;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Far Manager-style dual-panel file browser with integrated terminal.
 *
 * Layout:
 * +-------------------------------------+
 * | Toolbar [Toggle] [Theme] [Font]     |  <- Single toolbar with all controls
 * +------------------+------------------+
 * |   Left Panel     |   Right Panel    |  <- Horizontal SashForm (resizable)
 * |                  |                  |
 * +------------------+------------------+
 * |     FarTerminalCanvas               |  <- Bottom-anchored terminal
 * |     C:\> _                          |
 * +-------------------------------------+
 *
 * Ctrl+O toggles panels visibility.
 * Tab switches active panel.
 *
 * Extends TerminalWidget to reuse all terminal logic.
 * Overrides createContent() for custom layout with panels.
 * Overrides createCanvas() to use FarTerminalCanvas (bottom-anchored).
 */
public class FarFrame extends TerminalWidget {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private FarFrameSettings settings;
    private int instanceNumber;

    // Layout
    private Button togglePanelsButton;
    private SashForm mainSash;
    private SashForm panelsSash;

    // Panels
    private FilePanel leftPanel;
    private FilePanel rightPanel;
    private FilePanel activePanel;
    private boolean panelsVisible = true;
    private int[] savedSashWeights;

    // Far-style command execution
    private StringBuilder commandBuffer = new StringBuilder();
    private boolean commandMode = true; // true when waiting for input, false when process running

    // Panel theming
    private Combo panelThemeCombo;
    private PanelTheme currentPanelTheme = PanelTheme.LIGHT;

    /**
     * Panel color themes with full Far Manager-style palette.
     */
    public enum PanelTheme {
        LIGHT(
            0xFFFFFF,  // background: white
            0x000000,  // directory: black
            0x000000,  // file: black
            0x000000,  // executable: black
            0x000000,  // archive: black
            true       // show grid lines
        ),
        BLUE(
            0x000080,  // background: navy blue
            0xFFFFFF,  // directory: white
            0x00FFFF,  // file: cyan
            0x00FF00,  // executable: green
            0xFF00FF,  // archive: magenta
            false      // no grid lines (classic Far style)
        );

        public final int background;
        public final int directoryColor;
        public final int fileColor;
        public final int executableColor;
        public final int archiveColor;
        public final boolean showLines;

        PanelTheme(int bg, int dir, int file, int exe, int archive, boolean lines) {
            this.background = bg;
            this.directoryColor = dir;
            this.fileColor = file;
            this.executableColor = exe;
            this.archiveColor = archive;
            this.showLines = lines;
        }
    }

    public FarFrame(Subapp owner) {
        super(owner);
    }

    public int getInstanceNumber() {
        return instanceNumber;
    }

    public void setInstanceNumber(int instanceNumber) {
        this.instanceNumber = instanceNumber;
    }

    @Override
    public FrameId getId() {
        return FrameId.of(FarSubapp.class, FarFrame.class, String.valueOf(instanceNumber));
    }

    @Override
    public String getTitle() {
        return "Far #" + instanceNumber;
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    // =========================================================================
    // Custom Layout (override TerminalWidget default)
    // =========================================================================

    @Override
    public void saveInnerUISettings() {
        // Save panel directories
        if (leftPanel != null && leftPanel.getCurrentDirectory() != null) {
            settings.setLeftPanelDir(leftPanel.getCurrentDirectory().getAbsolutePath());
        }
        if (rightPanel != null && rightPanel.getCurrentDirectory() != null) {
            settings.setRightPanelDir(rightPanel.getCurrentDirectory().getAbsolutePath());
        }

        // Save sash weights
        if (mainSash != null && !mainSash.isDisposed()) {
            int[] weights = mainSash.getWeights();
            settings.setVerticalPanelWeight(weights[0]);
            settings.setVerticalTerminalWeight(weights[1]);
        }
        if (panelsSash != null && !panelsSash.isDisposed()) {
            int[] weights = panelsSash.getWeights();
            settings.setHorizontalSashWeight(weights[0]);
        }

        // Save panel theme and visibility
        settings.setPanelTheme(currentPanelTheme.name());
        settings.setPanelsVisible(panelsVisible);

        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = new FarFrameSettings();
        settings.setInstanceId(String.valueOf(instanceNumber));
        AppSettings2.load(settings);

        if (getChildren().length > 0) {
            log.warn("createContent() called but content already exists");
            return;
        }

        log.info("Creating FarFrame #{} content", instanceNumber);

        Display display = getDisplay();

        // Main layout
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        setLayout(layout);

        // 1. Toolbar (reuse procedure from TerminalWidget)
        createToolbar(this);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        addTogglePanelsButton();

        // 2. Main sash: panels on top, terminal at bottom
        mainSash = new SashForm(this, SWT.VERTICAL);
        mainSash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // 3. Panels sash: left and right panels
        panelsSash = new SashForm(mainSash, SWT.HORIZONTAL);

        // Shared favorites provider (uses FileBrowser2FrameSettings for global favorites)
        FavoritesProvider sharedFavorites = new SharedFavoritesProvider();

        // Left panel
        leftPanel = new FilePanel(panelsSash, SWT.BORDER, this, getApp());
        leftPanel.setSettingsKeyPrefix("far." + instanceNumber + ".left");
        leftPanel.setFavoritesProvider(sharedFavorites);
        leftPanel.setActive(true);
        activePanel = leftPanel;

        // Right panel
        rightPanel = new FilePanel(panelsSash, SWT.BORDER, this, getApp());
        rightPanel.setSettingsKeyPrefix("far." + instanceNumber + ".right");
        rightPanel.setFavoritesProvider(sharedFavorites);
        rightPanel.setActive(false);

        // Equal panel widths
        panelsSash.setWeights(new int[]{50, 50});

        // 4. Terminal canvas (overridden to use FarTerminalCanvas)
        createCanvas(mainSash);

        // 5. Setup buffer and parser (from TerminalWidget)
        setupBuffer();

        // 6. Wire canvas to buffer (from TerminalWidget)
        connectCanvasToBuffer();

        // 7. Setup dispose handler (overridden to add stopDirectoryPolling)
        setupDisposeHandler();

        // 8. Default weights: 70% panels, 30% terminal
        mainSash.setWeights(new int[]{70, 30});

        // 9. Setup callbacks
        setupPanelCallbacks();

        // 10. Global key filter for Ctrl+O and Tab
        display.addFilter(SWT.KeyDown, this::globalKeyHandler);

        // 11. Far-style: Don't start persistent shell, show prompt instead
        // start() is NOT called - we spawn per command

        // 12. Restore settings and show initial prompt
        display.asyncExec(() -> {
            if (!isDisposed()) {
                // Restore panel directories
                String leftDir = settings.getLeftPanelDir();
                if (leftDir != null && !leftDir.isEmpty()) {
                    File leftFile = new File(leftDir);
                    if (leftFile.isDirectory()) {
                        leftPanel.navigateTo(leftFile);
                    }
                }
                String rightDir = settings.getRightPanelDir();
                if (rightDir != null && !rightDir.isEmpty()) {
                    File rightFile = new File(rightDir);
                    if (rightFile.isDirectory()) {
                        rightPanel.navigateTo(rightFile);
                    }
                }

                // Restore sash weights
                mainSash.setWeights(new int[]{settings.getVerticalPanelWeight(), settings.getVerticalTerminalWeight()});
                panelsSash.setWeights(new int[]{settings.getHorizontalSashWeight(), 100 - settings.getHorizontalSashWeight()});

                // Restore panel theme
                String theme = settings.getPanelTheme();
                if ("BLUE".equalsIgnoreCase(theme)) {
                    setPanelTheme(PanelTheme.BLUE);
                    panelThemeCombo.select(1);
                } else {
                    setPanelTheme(PanelTheme.LIGHT);
                    panelThemeCombo.select(0);
                }

                // Restore panels visibility
                if (!settings.isPanelsVisible()) {
                    panelsVisible = true;  // Set to true so togglePanels() will hide
                    togglePanels();
                }

                showPrompt();
            }
        });
    }

    // =========================================================================
    // Far-style Command Execution
    // =========================================================================

    /**
     * Show command prompt based on active panel's directory.
     */
    private void showPrompt() {
        if (terminalBuffer == null || ansiParser == null) return;

        String dir = activePanel != null && activePanel.getCurrentDirectory() != null
                ? activePanel.getCurrentDirectory().getAbsolutePath()
                : System.getProperty("user.dir");

        synchronized (terminalBuffer) {
            ansiParser.process(dir + ">");
        }
        scheduleRender();
    }

    /**
     * Append text to terminal output.
     */
    private void appendOutput(String text) {
        if (terminalBuffer == null || ansiParser == null) return;

        synchronized (terminalBuffer) {
            ansiParser.process(text);
        }
        scheduleRender();
    }

    /**
     * Override key handling for Far-style input.
     * When in command mode: accumulate input locally.
     * When process running: forward to process.
     */
    @Override
    protected void handleKeyPress(org.eclipse.swt.events.KeyEvent e) {
        // If process is running, use normal terminal behavior
        if (conPty != null && running) {
            super.handleKeyPress(e);
            return;
        }

        // Command mode: accumulate input locally
        boolean ctrl = (e.stateMask & SWT.CTRL) != 0;

        // Ctrl+C in command mode - clear current input
        if (ctrl && (e.keyCode == 'c' || e.keyCode == 'C')) {
            commandBuffer.setLength(0);
            appendOutput("^C\r\n");
            showPrompt();
            e.doit = false;
            return;
        }

        // Ctrl+V - paste
        if (ctrl && (e.keyCode == 'v' || e.keyCode == 'V')) {
            paste();
            e.doit = false;
            return;
        }

        // Enter - execute command
        if (e.keyCode == SWT.CR || e.keyCode == SWT.LF) {
            String command = commandBuffer.toString().trim();
            commandBuffer.setLength(0);
            appendOutput("\r\n");

            if (!command.isEmpty()) {
                executeCommand(command);
            } else {
                showPrompt();
            }
            e.doit = false;
            return;
        }

        // Backspace - remove last character
        if (e.keyCode == SWT.BS) {
            if (commandBuffer.length() > 0) {
                commandBuffer.deleteCharAt(commandBuffer.length() - 1);
                // Send backspace-space-backspace to erase character on screen
                appendOutput("\b \b");
            }
            e.doit = false;
            return;
        }

        // Regular character - add to buffer and echo
        if (e.character >= 32 && e.character < 127) {
            commandBuffer.append(e.character);
            appendOutput(String.valueOf(e.character));
            e.doit = false;
            return;
        }
    }

    /**
     * Execute a command Far Manager-style.
     */
    private void executeCommand(String input) {
        // Check for built-in commands (cd, chdir)
        if (handleBuiltinCommand(input)) {
            showPrompt();
            return;
        }

        // Get working directory from active panel
        Path workingDir = activePanel.getCurrentDirectory().toPath();

        // Build command with cmd.exe wrapper
        String command = "cmd.exe /S /C \"" + input + "\"";

        log.info("Executing: {} in {}", input, workingDir);

        // Close any existing ConPty
        if (conPty != null) {
            conPty.close();
            conPty = null;
        }

        try {
            // Create new ConPty with working directory
            conPty = new com.sodol.dscw.subapps.terminal.ConPty();
            conPty.start(command, DEFAULT_COLS, DEFAULT_ROWS, workingDir);
            running = true;
            commandMode = false;

            // Start reader thread
            readerThread = new DSThread(this, this::farReadLoop, "Reader");
            readerThread.start();

        } catch (com.sodol.dscw.subapps.terminal.ConPty.ConPtyException e) {
            log.error("Failed to execute command: {}", e.getMessage());
            appendOutput("Error: " + e.getMessage() + "\r\n");
            showPrompt();
        }
    }

    /**
     * Handle built-in commands (cd, chdir).
     * @return true if command was handled, false otherwise
     */
    private boolean handleBuiltinCommand(String input) {
        String trimmed = input.trim();
        String[] parts = trimmed.split("\\s+", 2);
        String command = parts[0].toLowerCase();

        if (command.equals("cd") || command.equals("chdir")) {
            String target = parts.length > 1 ? parts[1].trim() : "";

            // Handle /D flag (ignored - we always change drives)
            if (target.toLowerCase().startsWith("/d ")) {
                target = target.substring(3).trim();
            }

            if (target.isEmpty()) {
                // Just "cd" - show current directory
                appendOutput(activePanel.getCurrentDirectory().getAbsolutePath() + "\r\n");
                return true;
            }

            // Resolve target directory
            Path newDir = resolveDirectory(target);
            if (newDir != null && Files.isDirectory(newDir)) {
                activePanel.navigateTo(newDir.toFile());
                log.debug("CD to: {}", newDir);
            } else {
                appendOutput("The system cannot find the path specified.\r\n");
            }
            return true;
        }

        return false;
    }

    /**
     * Resolve a directory path relative to active panel's current directory.
     */
    private Path resolveDirectory(String target) {
        Path currentDir = activePanel.getCurrentDirectory().toPath();

        // Handle special cases
        if (target.equals("..")) {
            return currentDir.getParent();
        }
        if (target.equals(".")) {
            return currentDir;
        }
        if (target.equals("\\") || target.equals("/")) {
            return currentDir.getRoot();
        }

        // Handle drive letter (e.g., "D:" or "D:\")
        if (target.length() >= 2 && target.charAt(1) == ':') {
            return Paths.get(target);
        }

        // Relative path
        return currentDir.resolve(target).normalize();
    }

    /**
     * Custom read loop that shows prompt when process exits.
     * Uses a watchdog thread to detect process exit since read() may block.
     */
    private void farReadLoop() {
        byte[] buffer = new byte[4096];
        log.debug("Far reader thread started");

        // Start watchdog thread to monitor process exit
        final com.sodol.dscw.subapps.terminal.ConPty ptyRef = conPty;
        DSThread watchdog = new DSThread(this, () -> {
            while (running && ptyRef != null) {
                try {
                    Thread.sleep(100);
                    if (!ptyRef.isRunning()) {
                        log.debug("Watchdog: process exited, closing ConPty to unblock read");
                        ptyRef.close();
                        break;
                    }
                } catch (InterruptedException e) {
                    break;
                }
            }
        }, "Watchdog");
        watchdog.start();

        while (running && conPty != null) {
            try {
                int bytesRead = conPty.read(buffer);
                if (bytesRead < 0) {
                    log.debug("Process exited (read returned -1)");
                    break;
                }

                if (bytesRead > 0) {
                    String output = new String(buffer, 0, bytesRead, java.nio.charset.StandardCharsets.UTF_8);
                    processOutput(output);
                }

            } catch (Exception e) {
                if (running) {
                    log.debug("Read interrupted or failed: {}", e.getMessage());
                }
                break;
            }
        }

        // Stop watchdog
        watchdog.interrupt();

        // Process finished - cleanup and show prompt
        running = false;
        commandMode = true;

        if (conPty != null) {
            conPty.close();
            conPty = null;
        }

        // Show prompt on UI thread
        Display display = getDisplay();
        if (display != null && !display.isDisposed()) {
            display.asyncExec(() -> {
                if (!isDisposed()) {
                    appendOutput("\r\n");
                    showPrompt();
                }
            });
        }

        log.debug("Far reader thread exiting");
    }

    /**
     * Add toggle panels button and panel theme combo to the toolbar.
     * Called after createToolbar().
     */
    private void addTogglePanelsButton() {
        // Need to adjust toolbar layout to accommodate new controls
        // Layout: Toggle, Sep, Terminal:, Combo, Panels:, Combo, Sep, Font
        GridLayout toolbarLayout = (GridLayout) toolbar.getLayout();
        toolbarLayout.numColumns = 8;

        // Get first child (the "Terminal:" label) to position toggle button before it
        Control[] children = toolbar.getChildren();
        Control firstChild = children.length > 0 ? children[0] : null;

        // Insert toggle button at the beginning
        togglePanelsButton = new Button(toolbar, SWT.PUSH);
        updateToggleButtonText();
        togglePanelsButton.setToolTipText("Toggle file panels (Ctrl+O)");
        togglePanelsButton.addListener(SWT.Selection, e -> togglePanels());
        if (firstChild != null) {
            togglePanelsButton.moveAbove(firstChild);
        }

        // Add separator after toggle button
        Label sep1 = new Label(toolbar, SWT.SEPARATOR | SWT.VERTICAL);
        GridData sep1Data = new GridData(SWT.CENTER, SWT.FILL, false, true);
        sep1Data.heightHint = 20;
        sep1.setLayoutData(sep1Data);
        sep1.moveAbove(firstChild);
        sep1.moveBelow(togglePanelsButton);

        // Add panel theme label and combo after the terminal theme combo
        // Find the existing separator (between themeCombo and fontButton)
        Control existingSep = null;
        for (Control c : toolbar.getChildren()) {
            if (c instanceof Label && (((Label)c).getStyle() & SWT.SEPARATOR) != 0) {
                // Check if this separator is after the themeCombo
                if (c != sep1) {
                    existingSep = c;
                    break;
                }
            }
        }

        // Panel theme label
        Label panelThemeLabel = new Label(toolbar, SWT.NONE);
        panelThemeLabel.setText("Panels:");
        if (existingSep != null) {
            panelThemeLabel.moveAbove(existingSep);
        }

        // Panel theme combo
        panelThemeCombo = new Combo(toolbar, SWT.DROP_DOWN | SWT.READ_ONLY);
        panelThemeCombo.setItems(new String[] { "Light", "Blue" });
        panelThemeCombo.select(0);
        panelThemeCombo.addListener(SWT.Selection, e -> {
            int idx = panelThemeCombo.getSelectionIndex();
            setPanelTheme(idx == 0 ? PanelTheme.LIGHT : PanelTheme.BLUE);
        });
        if (existingSep != null) {
            panelThemeCombo.moveAbove(existingSep);
            panelThemeCombo.moveBelow(panelThemeLabel);
        }

        toolbar.layout(true);
    }

    private void updateToggleButtonText() {
        if (togglePanelsButton != null && !togglePanelsButton.isDisposed()) {
            togglePanelsButton.setText(panelsVisible ? "Hide Panels" : "Show Panels");
        }
    }

    /**
     * Apply a color theme to both file panels.
     */
    private void setPanelTheme(PanelTheme theme) {
        currentPanelTheme = theme;
        if (leftPanel != null) {
            leftPanel.setTheme(
                theme.background,
                theme.directoryColor,
                theme.fileColor,
                theme.executableColor,
                theme.archiveColor,
                theme.showLines
            );
        }
        if (rightPanel != null) {
            rightPanel.setTheme(
                theme.background,
                theme.directoryColor,
                theme.fileColor,
                theme.executableColor,
                theme.archiveColor,
                theme.showLines
            );
        }
        log.debug("Panel theme changed to: {}", theme);
    }

    // =========================================================================
    // Override canvas creation to use FarTerminalCanvas
    // =========================================================================

    @Override
    protected TerminalCanvas createCanvas(Composite parent) {
        // Use bottom-anchored canvas instead of standard
        canvas = new FarTerminalCanvas(parent, SWT.V_SCROLL);
        return canvas;
    }

    // =========================================================================
    // Override canvas resize (only resize columns, not rows for bottom-anchoring)
    // =========================================================================

    @Override
    protected void handleCanvasResize() {
        if (canvas == null || canvas.isDisposed()) return;
        if (terminalBuffer == null) return;

        int cellWidth = canvas.getCellWidth();
        if (cellWidth == 0) return;

        org.eclipse.swt.graphics.Rectangle bounds = canvas.getClientArea();
        int newCols = bounds.width / cellWidth;

        if (newCols < 10) newCols = 10;

        int currentCols = terminalBuffer.getCols();

        // Only resize columns, not rows (for bottom-anchoring)
        if (newCols != currentCols) {
            log.debug("FarFrame resize: {} -> {} cols", currentCols, newCols);

            synchronized (terminalBuffer) {
                terminalBuffer.resize(newCols, terminalBuffer.getRows());
            }

            if (conPty != null && running) {
                try {
                    conPty.resize((short) newCols, (short) terminalBuffer.getRows());
                } catch (Exception e) {
                    log.warn("Failed to resize ConPTY: {}", e.getMessage());
                }
            }

            scheduleRender();
        }
    }

    // =========================================================================
    // Override dispose handler
    // =========================================================================

    @Override
    protected void setupDisposeHandler() {
        addDisposeListener(e -> {
            // Remove global key filter
            Display display = getDisplay();
            if (display != null && !display.isDisposed()) {
                display.removeFilter(SWT.KeyDown, this::globalKeyHandler);
            }

            // Stop terminal (from TerminalWidget)
            stop();

            // Dispose font (from TerminalWidget)
            if (terminalFont != null && !terminalFont.isDisposed()) {
                terminalFont.dispose();
            }
        });
    }

    // =========================================================================
    // Panel Callbacks
    // =========================================================================

    private void setupPanelCallbacks() {
        leftPanel.addOnDoubleClick(this::handleFileDoubleClick);
        rightPanel.addOnDoubleClick(this::handleFileDoubleClick);
    }

    // =========================================================================
    // Global Key Handler
    // =========================================================================

    private void globalKeyHandler(Event e) {
        Control focused = getDisplay().getFocusControl();
        if (focused == null || !isAncestor(focused)) {
            return;
        }

        boolean ctrl = (e.stateMask & SWT.CTRL) != 0;

        // Ctrl+O - toggle panels
        if (ctrl && (e.keyCode == 'o' || e.keyCode == 'O')) {
            togglePanels();
            e.type = SWT.None;
            e.doit = false;
            return;
        }

        // Tab - switch panels (only when panels visible and focus in panels)
        if (e.keyCode == SWT.TAB && panelsVisible) {
            if (isInPanels(focused)) {
                switchActivePanel();
                e.type = SWT.None;
                e.doit = false;
                return;
            }
        }

        // F-keys for file operations (only when in panels)
        if (panelsVisible && isInPanels(focused)) {
            switch (e.keyCode) {
                case SWT.F5:
                    copySelectedFile();
                    e.type = SWT.None;
                    e.doit = false;
                    return;
                case SWT.F6:
                    moveSelectedFile();
                    e.type = SWT.None;
                    e.doit = false;
                    return;
                case SWT.F8:
                    deleteSelectedFile();
                    e.type = SWT.None;
                    e.doit = false;
                    return;
            }
        }
    }

    private boolean isAncestor(Control control) {
        while (control != null) {
            if (control == this) return true;
            control = control.getParent();
        }
        return false;
    }

    private boolean isInPanels(Control control) {
        while (control != null) {
            if (control == leftPanel || control == rightPanel) return true;
            control = control.getParent();
        }
        return false;
    }

    // =========================================================================
    // Panel Toggle
    // =========================================================================

    private void togglePanels() {
        if (panelsVisible) {
            savedSashWeights = mainSash.getWeights();
            mainSash.setWeights(new int[]{0, 100});
            panelsSash.setVisible(false);
            canvas.setFocus();
        } else {
            panelsSash.setVisible(true);
            if (savedSashWeights != null) {
                mainSash.setWeights(savedSashWeights);
            } else {
                mainSash.setWeights(new int[]{70, 30});
            }
            activePanel.focusTable();
        }

        panelsVisible = !panelsVisible;
        updateToggleButtonText();
        log.debug("Panels toggled: visible={}", panelsVisible);
    }

    // =========================================================================
    // Active Panel Switching
    // =========================================================================

    private void switchActivePanel() {
        if (activePanel == leftPanel) {
            activePanel = rightPanel;
            leftPanel.setActive(false);
            rightPanel.setActive(true);
        } else {
            activePanel = leftPanel;
            leftPanel.setActive(true);
            rightPanel.setActive(false);
        }

        activePanel.focusTable();
        log.debug("Switched to {} panel", activePanel == leftPanel ? "left" : "right");
    }

    private FilePanel getOtherPanel() {
        return activePanel == leftPanel ? rightPanel : leftPanel;
    }

    // =========================================================================
    // File Operations
    // =========================================================================

    private void handleFileDoubleClick(Path path) {
        if (path == null) return;

        File file = path.toFile();
        if (file.isDirectory()) {
            return;
        }

        String name = file.getName().toLowerCase();
        if (name.endsWith(".exe") || name.endsWith(".bat") || name.endsWith(".cmd") || name.endsWith(".ps1")) {
            String command = "\"" + file.getAbsolutePath() + "\"\r";
            if (name.endsWith(".ps1")) {
                command = "powershell -ExecutionPolicy Bypass -File \"" + file.getAbsolutePath() + "\"\r";
            }
            write(command);
            if (panelsVisible) {
                togglePanels();
            }
        } else {
            try {
                Desktop.getDesktop().open(file);
            } catch (IOException e) {
                log.error("Failed to open file: {}", e.getMessage());
            }
        }
    }

    private void copySelectedFile() {
        FarFileOps.copyWithConfirm(getShell(),
                activePanel.getSelectedFile(),
                getOtherPanel().getCurrentDirectory(),
                () -> getOtherPanel().refresh());
    }

    private void moveSelectedFile() {
        FarFileOps.moveWithConfirm(getShell(),
                activePanel.getSelectedFile(),
                getOtherPanel().getCurrentDirectory(),
                () -> { activePanel.refresh(); getOtherPanel().refresh(); });
    }

    private void deleteSelectedFile() {
        FarFileOps.deleteWithConfirm(getShell(),
                activePanel.getSelectedFile(),
                () -> activePanel.refresh());
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ROUTED_VISIBLE) {
            log.debug("FarFrame #{} activated", instanceNumber);
            if (leftPanel != null) leftPanel.onActivated();
            if (rightPanel != null) rightPanel.onActivated();
            if (panelsVisible && activePanel != null) {
                activePanel.focusTable();
            } else if (canvas != null) {
                canvas.setFocus();
            }
            layout(true, true);
        } else if (oldState == FrameState.ROUTED_VISIBLE) {
            log.debug("FarFrame #{} deactivated", instanceNumber);
            if (leftPanel != null) leftPanel.onDeactivated();
            if (rightPanel != null) rightPanel.onDeactivated();
        }
    }

    @Override
    public void handleCloseRequest() {
        log.debug("FarFrame #{} close requested", instanceNumber);

        if (leftPanel != null) leftPanel.saveState();
        if (rightPanel != null) rightPanel.saveState();

        stop();

        SubappManager sm = this.getApp().getSubappManager();
        if (sm != null) {
            Subapp subapp = sm.getSubapp(FarSubapp.class);
            if (subapp != null) {
                subapp.onFrameClosed(this);
            }
        }

        dispose();
    }

    @Override
    public boolean acceptsSnippets() {
        return true;
    }

    @Override
    public void insertSnippet(String snippet) {
        if (running) {
            write(snippet);
        }
    }

    // =========================================================================
    // Shared Favorites Provider
    // =========================================================================

    /**
     * Favorites provider that shares favorites with FileBrowser2Frame.
     * All file panels (FB2 and Far) use the same FavoritesSettings instance from DefaultSubapp.
     */
    private class SharedFavoritesProvider implements FavoritesProvider {
        private final FavoritesSettings favSettings;

        SharedFavoritesProvider() {
            DefaultSubapp ds = (DefaultSubapp) getApp().getSubappManager()
                .getSubapp(DefaultSubapp.class);
            this.favSettings = ds.getFavoritesSettings();
        }

        @Override
        public String getFavorites() {
            return favSettings.getFavorites();
        }

        @Override
        public void setFavorites(String favorites) {
            favSettings.setFavorites(favorites);
        }
    }
}
