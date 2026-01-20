package com.sodol.dscw;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import com.sodol.dscw.debug_api.DebugApiServer;
import com.sodol.dscw.subapps.defaultsubapp.*;
import com.sodol.dscw.ui.IconCache;
import com.sodol.infra.*;
import com.sodol.infra.buildnumber.BuildNumber;
import com.sodol.infra.windows.Kernel32;
import com.sodol.infra.windows.User32;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.*;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

public abstract class BaseApp_Foundation extends DefaultSubapp implements App {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected Path workingDirectory;
    protected boolean noDebugApiFlag;
    protected AppArgs appArgs;

    protected DebugSettings debugSettings;
    protected String buildNumber;

    protected TrayItem trayItem;
    protected Image appIcon;

    // Single-instance enforcement (held for process lifetime)
    @SuppressWarnings("unused")
    private static Arena mutexArena;
    @SuppressWarnings("unused")
    private static MemorySegment mutexHandle;

    protected Display display;
    protected Shell shell;

    protected List<String> appClasses;

    protected  Font appFont;

    protected  DSBaseAppToolbar toolbar;
    protected  DSBaseAppStatusBar statusBar;

    protected  DSBaseAppMenu menu;

    protected  ErrorCollector errorCollector;

    protected DebugCursorImage debugCursorImage;

    protected DebugCursor debugCursor;

    protected DebugApiServer debugApiServer;

    // DPI scaling factors
    protected  double dpiScaleX = 1.0;
    protected  double dpiScaleY = 1.0;

    protected IconCache iconCache;

    // Logging settings (loaded from JSON before SQLite)
    protected LoggingSettings loggingSettings;
    protected ClassLogLevelsSettings classLogLevelsSettings;

    // Mayak proxy defaults (shared by all subapps)
    public static final String MAYAK_URL_DEFAULT = "http://192.168.1.17:8080";
    public static final String MAYAK_SECRET_DEFAULT = "mayak-secret-change-me";

    // Standard timestamp format for database storage (local time, no timezone)
    public static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    public DebugApiServer getDebugApiServer() {
        return debugApiServer;
    }

    public double getDpiScaleX() {
        return dpiScaleX;
    }

    public double getDpiScaleY() {
        return dpiScaleY;
    }

    public DebugCursor getDebugCursor() {
        return debugCursor;
    }

    public DebugCursorImage getDebugCursorImage() {
        return debugCursorImage;
    }

    public  ErrorCollector getErrorCollector() {
        return errorCollector;
    }

    protected Font chatInputFont;

    public Font getChatInputFont() {
        return chatInputFont;
    }

    public  DSBaseAppMenu getMenu() {
        return menu;
    }

    public List<String> getAppClasses() {
        return appClasses;
    }

    public  DSBaseAppToolbar getToolbar() {
        return toolbar;
    }

    public  DSBaseAppStatusBar getStatusBar() {
        return statusBar;
    }

    public  Font getAppFont() {
        return appFont;
    }

    public Display getDisplay() {
        return display;
    }

    public Shell getShell() {
        return shell;
    }

    public Path getWorkingDirectory() {
        return workingDirectory;
    }

    public boolean isNoDebugApiFlag() {
        return noDebugApiFlag;
    }

    public AppArgs getAppArgs() {
        return appArgs;
    }

    public DebugSettings getDebugSettings() {
        return debugSettings;
    }

    public String getBuildNumber() {
        return buildNumber;
    }

    public TrayItem getTrayItem() {
        return trayItem;
    }

    public Image getAppIcon() {
        return appIcon;
    }



    /**
     * Show error dialog for startup failures (when no console is available).
     * Uses native Windows MessageBox instead of SWT (works even if SWT fails to initialize).
     * Copies diagnostic text to clipboard automatically.
     */
    public void showStartupErrorDialog(String errorMessage, String[] args) {
        // Build diagnostic text
        StringBuilder sb = new StringBuilder();
        sb.append("Startup Error\n\n");
        sb.append(errorMessage).append("\n\n");
        sb.append("─────────────────────────────────────────────\n");
        sb.append("Diagnostic Information\n");
        sb.append("─────────────────────────────────────────────\n");
        sb.append("Executable:         ").append(System.getProperty("launcher.cmdline")).append("\n");
        sb.append("Current directory:  ").append(System.getProperty("user.dir")).append("\n");
        sb.append("Java version:       ").append(System.getProperty("java.version")).append("\n");
        sb.append("Build:              ").append(getBuildNumber()).append("\n");
        sb.append("─────────────────────────────────────────────\n\n");
        //sb.append("Usage: ").append(getAppName()).append(" --wd <working_directory>\n\n");
        sb.append("(This message has been copied to clipboard)");

        String diagnosticText = sb.toString();

        // Copy to clipboard using AWT (no SWT dependency)
        try {
            java.awt.datatransfer.StringSelection selection =
                    new java.awt.datatransfer.StringSelection(diagnosticText);
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(selection, null);
        } catch (Exception e) {
            // Clipboard failed - not critical, continue showing dialog
        }

        // Show native Windows MessageBox
        User32.MessageBox(
                this.getClass().getName() + " - Startup Error",
                diagnosticText,
                User32.MB_OK | User32.MB_ICONERROR
        );
    }

    public void hideToTray(Runnable onRestore) {
        log.debug("hideToTray() called, current trayItem={}", this.getApp().getTrayItem());
        if (this.getApp().getTrayItem() == null) {
            log.debug("Creating new tray item, appIcon={}, appName={}", this.getApp().getAppIcon(), this.getApp().getAppName());
            this.trayItem = BaseApp_Foundation.createSystemTray(this.getApp().getDisplay(), this.getApp().getShell(), this.getApp().getAppIcon(), this.getApp().getAppName(),
                    onRestore, () -> { exitApplication(); });
            log.debug("createSystemTray() returned trayItem={}", trayItem);
        }
        this.getApp().getShell().setVisible(false);
        log.debug("Shell hidden, final trayItem={}", this.getApp().getTrayItem());
    }

    /**
     * Restore window from tray.
     */
    public void restoreFromTray() {
        log.debug("restoreFromTray() called");
        Shell shell = this.getApp().getShell();
        shell.setVisible(true);
        shell.setMinimized(false);
        shell.layout(true, true);
        shell.forceActive();
        if (this.trayItem != null) {
            log.debug("Disposing trayItem={}", this.trayItem);
            this.trayItem.dispose();
            this.trayItem = null;
            log.debug("trayItem disposed and cleared");
        }
        log.debug("Window restored from tray");
    }

    /**
     * Check for single instance using Windows mutex.
     * If another instance is running, activates its window and exits.
     * Call as the first thing in run() before any initialization.
     *
     * @param mutexName Global mutex name (e.g., "Global\\MayakApp_SingleInstance")
     * @param windowTitlePrefix Window title prefix for finding existing window
     */
    protected void checkSingleInstance(String mutexName, String windowTitlePrefix) {
        log.info("Single-instance check: mutex={}, pid={}", mutexName, ProcessHandle.current().pid());

        mutexArena = Arena.ofAuto();
        mutexHandle = Kernel32.TryAcquireMutex(mutexArena, mutexName);

        log.info("TryAcquireMutex result: {}",
            mutexHandle == null ? "NULL (another instance running)" :
            "handle=0x" + Long.toHexString(mutexHandle.address()));

        if (mutexHandle == null) {
            log.info("Another instance detected, activating existing window");
            MemorySegment hwnd = User32.FindWindowByPrefix(windowTitlePrefix);
            if (hwnd != null && hwnd.address() != 0) {
                User32.ActivateWindow(hwnd);
            }
            log.info("Exiting (single-instance enforcement)");
            System.exit(0);
        }

        log.info("Mutex acquired, proceeding with startup");
    }

    /**
     * Enforce single instance using Windows mutex based on actual app class.
     * Called automatically in initPreUI() after logging is initialized.
     * Subclasses override with empty body to allow multiple instances.
     */
    protected void enforceSingleInstance() {
        String className = this.getClass().getName();
        String simpleName = this.getClass().getSimpleName();
        String mutexName = "Global\\" + className.replace('.', '_') + "_SingleInstance";

        checkSingleInstance(mutexName, simpleName);
    }

    /**
     * Read logging detail level from settings file.
     * Called before AppLogger.initialize() so no logging here.
     * @return "line" (default), "method", or "class"
     */
/*
    public static String readLoggingDetail(Path settingsFile) {
        return readLoggingSettings(settingsFile).detail();
    }
*/


    /**
     * Create font with hard-coded defaults.
     * @return Font (caller must dispose)
     */
    public  Font createFont(Display display) {
        // Hard-coded defaults: Segoe UI, 9pt, normal
        Font font = createFont(display, "Segoe UI", 9, SWT.NORMAL);
        log.debug("Font created: Segoe UI 9pt");
        return font;
    }

    /**
     * Create a font with ClearType quality for crisp rendering on Windows.
     * All font creation in the app should go through this method.
     */
    public Font createFont(Display display, String name, int size, int style) {
        FontData fd = new FontData(name, size, style);
        fd.data.lfQuality = 5;  // CLEARTYPE_QUALITY
        return new Font(display, fd);
    }

    /**
     * Setup system tray.
     * @return TrayItem or null if tray not available
     */
    public static TrayItem createSystemTray(Display display, Shell shell, Image icon,
                                            String appName, Runnable onRestore, Runnable onExit) {
        log.debug("createSystemTray() called, icon={}, appName={}", icon, appName);

        Tray tray = display.getSystemTray();
        log.debug("systemTray={}", tray);
        if (tray == null) {
            log.warn("System tray not available");
            return null;
        }

        TrayItem trayItem = new TrayItem(tray, SWT.NONE);
        log.debug("created TrayItem={}", trayItem);
        trayItem.setToolTipText(appName);

        if (icon != null) {
            trayItem.setImage(icon);
            log.debug("tray icon image set");
        } else {
            log.warn("icon is NULL - tray item will be invisible!");
        }

        // Left click - restore
        trayItem.addListener(SWT.Selection, e -> onRestore.run());

        // Right click menu
        Menu trayMenu = new Menu(shell, SWT.POP_UP);

        MenuItem showItem = new MenuItem(trayMenu, SWT.PUSH);
        showItem.setText("Show");
        showItem.addListener(SWT.Selection, e -> onRestore.run());

        new MenuItem(trayMenu, SWT.SEPARATOR);

        MenuItem exitItem = new MenuItem(trayMenu, SWT.PUSH);
        exitItem.setText("Exit");
        exitItem.addListener(SWT.Selection, e -> onExit.run());

        trayItem.addListener(SWT.MenuDetect, e -> trayMenu.setVisible(true));

        log.debug("createSystemTray() returning trayItem={}", trayItem);
        return trayItem;
    }

    /**
     * Restore window state from DefaultSubappSettings.
     * If no saved state (window_x is NULL), uses default bounds.
     */
    public void restoreWindowState() {
        Shell shell = this.getApp().getShell();
        Display display = this.getApp().getDisplay();
        if (shell == null || display == null) {
            log.warn("Cannot restore window state: shell or display is null");
            return;
        }

        DefaultSubappSettings settings = getDefaultSubappSettings();
        if (settings == null) {
            log.debug("Settings not loaded, using default bounds");
            setDefaultShellBounds(shell, display);
            return;
        }

        Integer x = settings.getWindowX();
        if (x == null) {
            // No saved window state, use defaults
            log.debug("No saved window state, using default bounds");
            setDefaultShellBounds(shell, display);
            return;
        }

        // Restore saved bounds
        Integer y = settings.getWindowY();
        Integer width = settings.getWindowWidth();
        Integer height = settings.getWindowHeight();
        boolean maximized = settings.isWindowMaximized();

        shell.setBounds(x, y, width, height);
        if (maximized) {
            shell.setMaximized(true);
        }

        log.debug("Restored window state: {}x{}+{}+{} maximized={}", width, height, x, y, maximized);
    }

    /**
     * Save window state to DefaultSubappSettings.
     * Saves bounds only when not maximized (to preserve restore size).
     */
    public void saveWindowState() {
        Shell shell = this.getApp().getShell();
        if (shell == null || shell.isDisposed()) {
            return;
        }

        DefaultSubappSettings settings = getDefaultSubappSettings();

        boolean maximized = shell.getMaximized();
        settings.setWindowMaximized(maximized);

        // Only save bounds when not maximized (preserve the restore size)
        if (!maximized) {
            Rectangle bounds = shell.getBounds();
            settings.setWindowX(bounds.x);
            settings.setWindowY(bounds.y);
            settings.setWindowWidth(bounds.width);
            settings.setWindowHeight(bounds.height);
        }

        // No immediate save - settings saved on app exit
        log.debug("Window state updated: maximized={}", maximized);
    }

    // loadClassLogLevels() merged into initLoggingStage2()

    /**
     * Set default shell size and position (left-aligned, full height, 60% width).
     */

    public static void setDefaultShellBounds(Shell shell, Display display) {
        Rectangle bounds = getDefaultWindowBounds(display);
        shell.setBounds(bounds);
    }

    /**
     * Compute default window bounds: 65% width, full height, left-aligned.
     */
    public static Rectangle getDefaultWindowBounds(Display display) {
        Rectangle workArea = display.getPrimaryMonitor().getClientArea();
        int defaultWidth = (int) (workArea.width * 0.65);
        int defaultHeight = workArea.height;
        int defaultX = workArea.x;
        int defaultY = workArea.y;
        return new Rectangle(defaultX, defaultY, defaultWidth, defaultHeight);
    }

    public void initPreLogging(String[] args) {
        this.appArgs = new AppArgs(args);

        // Consume --wd (required)
        String wdValue = appArgs.consumeOption("--wd");
        if (wdValue == null) {
            throw new RuntimeException("--wd <path> is required");
        }
        this.workingDirectory = Path.of(wdValue);

        if (!Files.exists(workingDirectory)) {
            throw new RuntimeException("Working directory does not exist: " + workingDirectory);
        }
        if (!Files.isDirectory(workingDirectory)) {
            throw new RuntimeException("Working directory path is not a directory: " + workingDirectory);
        }

        // Consume --no-debug-api
        noDebugApiFlag = appArgs.consumeSwitch("--no-debug-api");

        this.debugSettings = new DebugSettings(workingDirectory);
        this.buildNumber = BuildNumber.VALUE;
    }

    // Create the main shell.
    public Shell createShell() {

        this.shell = new Shell(display);
        shell.setText(this.getApp().getAppName() + " [" + this.getApp().getBuildNumber() + "]");
        shell.setMinimumSize(400, 300);

        // Minimize-on-close: intercept close and hide to tray instead
        shell.addListener(SWT.Close, e -> {
            // Check if force exit (File→Exit bypasses tray)
            if (isForceExit()) {
                return; // Allow close
            }

            // Check minimize-on-close setting
                DefaultSubappSettings settings = getDefaultSubappSettings();
                if (settings.isMinimizeOnClose()) {
                    e.doit = false; // Cancel close
                    hideToTray(this::restoreFromTray);
                    log.debug("Close intercepted, hiding to tray");
                }
        });

        // Minimize-to-tray: intercept minimize and hide to tray instead
        shell.addListener(SWT.Iconify, e -> {
                DefaultSubappSettings settings = getDefaultSubappSettings();
                if (settings != null && settings.isMinimizeToTray()) {
                    e.doit = false; // Cancel minimize
                    hideToTray(this::restoreFromTray);
                    log.debug("Minimize intercepted, hiding to tray");
                }
        });

        return shell;
    }

    private static String formatArgs(String[] args) {
        if (args == null || args.length == 0) return "<none>";
        return String.join(" ", args);
    }

    /**
     * Stage 1: Initialize basic logging BEFORE SQLite.
     * Uses hardcoded defaults (TRACE, "line" pattern) to capture early startup.
     */
    public void initLoggingStage1(String[] args) {

        AppLogger.initializeBasic(getWorkingDirectory(), this.getClass());

        // Create and add UIAppender for LogFrame
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        UIAppender uiAppender = new UIAppender(this.getApp());
        uiAppender.setContext(context);
        PatternLayoutEncoder encoder = new PatternLayoutEncoder();
        encoder.setContext(context);
        encoder.setPattern(AppLogger.getLogPattern());
        encoder.start();
        uiAppender.setEncoder(encoder);
        uiAppender.start();
        AppLogger.addAppender(uiAppender);

        // Flush early buffered logs now that all appenders are attached
        AppLogger.flushEarlyLogs();

        // Log PID (now goes to both file and UI)
        log.info("PID: {}", ProcessHandle.current().pid());
        log.info("Logging Stage 1: basic initialization complete");
        log.info("DPI awareness: {}", DpiAwareness.getCurrentDpiAwareness());
        log.info("Command line: {}", formatArgs(args));
        log.info("Working directory: {}", workingDirectory);
        log.debug("Build number: {}", this.getApp().getBuildNumber());
    }

    /**
     * Stage 2: Apply logging configuration from JSON settings.
     * Called with settings loaded from JSON before SQLite initialization.
     *
     * @param settings Global logging settings (mode, detail, level)
     * @param classLevels Per-class log level overrides
     */
    public void initLoggingStage2(LoggingSettings settings, ClassLogLevelsSettings classLevels) {
        // Store references for later access (e.g., LoggingOptionsDialog)
        this.loggingSettings = settings;
        this.classLogLevelsSettings = classLevels;

        AppLogger.LogDetailLevel detail = settings.getLoggingDetail();
        AppLogger.LoggingMode mode = settings.getLoggingMode();
        Level level = settings.getAppLogLevel();
        if (level == null) level = Level.TRACE;

        // Apply global settings
        AppLogger.reconfigure(detail, mode, level);
        AppLogger.setAppLogLevel(level);

        // If per-class mode, apply individual class levels
        if (mode == AppLogger.LoggingMode.CLASS) {
            Map<String, Level> levelMap = new HashMap<>();
            if (classLevels != null && classLevels.getRows() != null) {
                for (ClassLogLevelRow row : classLevels.getRows()) {
                    Level classLevel = (row.getLevel() != null) ? row.getLevel().toLogback() : null;
                    if (classLevel != null) {
                        levelMap.put(row.getClassName(), classLevel);
                    }
                }
            }
            if (!levelMap.isEmpty()) {
                AppLogger.setClassLogLevels(levelMap);
                log.debug("Applied {} per-class log levels", levelMap.size());
            }
        }

        log.trace("Logging Stage 2: mode={}, detail={}, appLevel={}", mode, detail, level);
    }

    /**
     * Get the logging settings (loaded from JSON).
     */
    public LoggingSettings getLoggingSettings() {
        return loggingSettings;
    }

    /**
     * Get the per-class log level settings (loaded from JSON).
     */
    public ClassLogLevelsSettings getClassLogLevelsSettings() {
        return classLogLevelsSettings;
    }

    private static void scanDirectory(File dir, String packagePrefix, List<String> classes) {
        File[] files = dir.listFiles();
        if (files == null) return;

        for (File file : files) {
            if (file.isDirectory()) {
                String newPrefix = packagePrefix.isEmpty() ? file.getName() : packagePrefix + "." + file.getName();
                scanDirectory(file, newPrefix, classes);
            } else if (file.getName().endsWith(".class") && !file.getName().contains("$")) {
                String className;
                if (packagePrefix.isEmpty()) {
                    className = file.getName().replace(".class", "");
                } else {
                    className = packagePrefix + "." + file.getName().replace(".class", "");
                }
                if (className.startsWith("com.sodol.")) {
                    classes.add(className);
                }
            }
        }
    }

    private static void scanJar(File jarFile, List<String> classes) {
        try (JarFile jar = new JarFile(jarFile)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.endsWith(".class") && name.startsWith("com/sodol/") && !name.contains("$")) {
                    String className = name.replace("/", ".").replace(".class", "");
                    if (!classes.contains(className)) {
                        classes.add(className);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to scan JAR {}: {}", jarFile.getName(), e.getMessage());
        }
    }

    /**
     * Scan classpath for com.sodol.* classes.
     * Called once at startup, result cached in sodolClasses.
     */
    protected void scanClasses() {
        List<String>  classes = new ArrayList<>();

        String classpath = System.getProperty("java.class.path");
        if (classpath == null || classpath.isEmpty()) {
            log.warn("java.class.path is empty");
            return;
        }

        String[] entries = classpath.split(File.pathSeparator);
        for (String entry : entries) {
            File file = new File(entry);
            if (!file.exists()) continue;

            if (file.isDirectory()) {
                scanDirectory(file, "", classes);
            } else if (entry.endsWith(".jar")) {
                // Skip third-party JARs in lib/ folder
                if (entry.contains(File.separator + "lib" + File.separator)) {
                    continue;
                }
                scanJar(file, classes);
            }
        }

        classes.sort(String::compareTo);
        appClasses = classes;
        log.debug("Found {} com.sodol.* classes", classes.size());
    }

    // =========================================================================
    // Image Scaling Utilities
    // =========================================================================


    protected void exitApplication() {
    }

    public boolean isForceExit() {
        return true;
    }

    public void initFontsFromSettings() {
        // App font (used by most controls)
        FontSettings appFontSettings = defaultSubappSettings.getAppFont();
        this.appFont = new Font(this.getApp().getDisplay(),
                appFontSettings.getName(), appFontSettings.getHeight(), appFontSettings.getStyle());
        log.debug("App font initialized: {} {}", appFontSettings.getName(), appFontSettings.getHeight());

        // Chat input font (used by chat areas in Claude, Kleopatra, etc.)
        FontSettings chatFontSettings = defaultSubappSettings.getChatAreaFont();
        this.chatInputFont = new Font(this.getApp().getDisplay(),
                chatFontSettings.getName(), chatFontSettings.getHeight(), chatFontSettings.getStyle());
        log.debug("Chat input font initialized: {} {}", chatFontSettings.getName(), chatFontSettings.getHeight());
    }

    public  Path getCloudStoragePath() {
        // Try to get from settings if DefaultSubapp is initialized
            DefaultSubappSettings settings = getDefaultSubappSettings();
            if (settings != null) {
                String path = settings.getCloudStoragePath();
                if (path != null && !path.isEmpty()) {
                    return Path.of(path);
                }
            }

        // Fallback: compute default (used during populateDefaults or early startup)
        return computeDefaultCloudStoragePath();
    }

    private static Path computeDefaultCloudStoragePath() {
        String userHome = System.getProperty("user.home");
        Path oneDrivePath = Path.of(userHome, "OneDrive", ".dscw");
        if (Files.isDirectory(Path.of(userHome, "OneDrive"))) {
            return oneDrivePath;
        }
        return Path.of(userHome, ".dscw");
    }

    @Override
    public void notifyGlobalFontChanged(Font font) {
        this.appFont = font;
        List<ContentFrame> allFrames = getAllFrames();
        log.trace("Broadcasting global font change to {} frames", allFrames.size());
        for (ContentFrame frame : allFrames) {
            try {
                frame.onGlobalFontChanged(font);
            } catch (Exception e) {
                log.error("Error notifying frame {} of font change: {}",
                        frame.getId(), e.getMessage(), e);
            }
        }
    }
    public void notifyChatInputFontChanged(Font font) {
        List<ContentFrame> allFrames = getAllFrames();
        log.debug("Broadcasting chat input font change to {} frames", allFrames.size());
        for (ContentFrame frame : allFrames) {
            try {
                frame.onChatInputFontChanged(font);
            } catch (Exception e) {
                log.error("Error notifying frame {} of chat input font change: {}",
                        frame.getId(), e.getMessage(), e);
            }
        }
    }

    public Font createFont() {
        // Hard-coded defaults: Segoe UI, 9pt, normal
        Font font = createFont(display, "Segoe UI", 9, SWT.NORMAL);
        log.debug("Font created: Segoe UI 9pt");
        return font;
    }

    @Override
    public IconCache getIconCache() {
        return iconCache;
    }
}
