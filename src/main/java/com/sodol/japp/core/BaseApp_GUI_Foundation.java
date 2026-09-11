package com.sodol.japp.core;

import com.sodol.japp.debug_api.DebugApiServer;
import com.sodol.japp.debug_api.DebugCursor;
import com.sodol.japp.debug_api.DebugCursorImage;
import com.sodol.infra.AppLogger;
import com.sodol.infra.ParentProcessTree;
import com.sodol.infra.buildnumber.BuildNumber;
import com.sodol.infra.windows.Shell32;
import com.sodol.infra.windows.WindowsNotification;
import com.sodol.infra.windows.User32;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_No_UI_Gen;
import com.sodol.japp.core.cfg.DS_Label;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.LoggingTabProducer;
import com.sodol.japp.ui.options.OptionsDlg;
import com.sodol.japp.ui.options.OptionsDlgTabProducer;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.events.ShellEvent;
import org.eclipse.swt.events.ShellListener;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Monitor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.*;

import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;

public class BaseApp_GUI_Foundation extends BaseApp_Generic_Foundation implements ShellListener, DS_Cfg, OptionsDlgTabProducer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected Display display;
    protected Shell shell;

    protected Composite contentArea;

    protected IconCache iconCache;

    protected TrayItem trayItem;
    protected TrayIconManager trayIconManager;
    /** All sizes loaded from the app .ico (owned by iconCache). Window icon itself comes from the exe. */
    protected Image[] appIcons;
    /** Size closest to 32px from appIcons. Used by the tray icon and getAppIcon(). */
    protected Image appIcon;

    protected BaseAppToolbar toolbar;
    protected BaseAppStatusBar statusBar;

    @DS_ORM
    @DS_Label("Application Font")
    protected FontDataCfg appFontDataCfg = new FontDataCfg();

    @DS_ORM
    @DS_Label("Default editor font")
    protected FontDataCfg defaultEditorFontDataCfg = new FontDataCfg();

    @DS_ORM
    @DS_Label("Default monospaced font")
    protected FontDataCfg defaultMonospacedFontDataCfg = new FontDataCfg();

    @DS_ORM
    @DS_No_UI_Gen
    protected RectangleCfg windowBounds = new RectangleCfg();

    @DS_ORM
    @DS_No_UI_Gen
    protected boolean windowMaximized;

    @DS_ORM
    @DS_No_UI_Gen
    protected int windowMonitorIndex;

    @DS_ORM
    protected boolean minimizeToTray;
    @DS_ORM
    protected boolean minimizeOnClose;
    @DS_ORM
    protected boolean startMinimized;
    @DS_ORM
    @DS_Label("Always show tray icon")
    protected boolean alwaysShowTrayIcon = true;


    protected BaseAppMenu appMenu;

    protected LoggingTabProducer loggingTabProducer;

    protected boolean forceExit;

    private boolean criticalState = false;

    protected double dpiScaleX = 1.0;
    protected double dpiScaleY = 1.0;

    protected DebugApiServer debugApiServer;
    protected DebugCursorImage debugCursorImage;
    protected DebugCursor debugCursor;

    public BaseApp_GUI_Foundation() {

    }

    protected void initDefaults() {
        windowBounds.fromRectangle(getDefaultWindowBounds(display));
    }

    protected void initIconCache() {
        ProjectApps projectApps = new ProjectApps(getWorkingDirectory());
        this.iconCache = new IconCache(this.display, getWorkingDirectory());

        String iconPath = projectApps.getIconPathForClass(this.getClass().getName());
        Image[] appIcons = null;
        if (iconPath != null) {
            appIcons = iconCache.loadIcons(getDisplay(), getWorkingDirectory().resolve(iconPath));
        }
        if (appIcons == null || appIcons.length == 0) {
            // Fallback to default
            appIcons = iconCache.get(IconCache.APP);
        }
        this.appIcons = appIcons;
        this.appIcon = pickIconClosestTo(appIcons, 32);
        if (appIcon == null) {
            log.warn("App icon not loaded (iconPath={}), tray icon will be empty", iconPath);
        } else {
            log.debug("App icon: {}x{} from {} size(s)", appIcon.getBounds().width, appIcon.getBounds().height, appIcons.length);
        }
    }

    /** Returns the image whose width is closest to targetSize, or null if the array is empty. */
    protected static Image pickIconClosestTo(Image[] images, int targetSize) {
        if (images == null) {
            return null;
        }
        Image best = null;
        int bestDiff = Integer.MAX_VALUE;
        for (Image img : images) {
            if (img == null || img.isDisposed()) {
                continue;
            }
            int diff = Math.abs(img.getBounds().width - targetSize);
            if (diff < bestDiff) {
                best = img;
                bestDiff = diff;
            }
        }
        return best;
    }

    protected void initDisplay() {
        this.display = new Display();
        Global_UI_Utils.setDISPLAY(display);
    }

    protected void initUI() {
        System.setProperty("swt.library.path", getWorkingDirectory() + "/data/swt_dlls");

        initDisplay();

        initIconCache();

        /////////////////////////// Shell

        this.shell = new Shell(display);

        // Set up the layout
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        shell.setLayout(layout);

        /// ///////////////////////////

        shell.addShellListener(this);

        //////////// DPI (must be after shell creation — GetDpiForWindow needs a window handle)

        try {
            int dpi = User32.GetDpiForWindow(shell.handle);
            dpiScaleX = dpi / 96.0;
            dpiScaleY = dpi / 96.0;
            log.info("DPI: {} (scaling factors: x={}, y={})", dpi, dpiScaleX, dpiScaleY);
        } catch (Exception e) {
            log.warn("Failed to get DPI scaling, using 1.0: {}", e.getMessage());
        }

        //if (appIcons != null && appIcons.length > 0) {
        // keep commented for reference. Now the app should use the icon embedded in the exe.
        // shell.setImages(appIcons);
        //    this.appIcon = appIcons[0];
        //}

        shell.setText(this.getClass().getSimpleName() + " [" + BuildNumber.VALUE + "]");
        shell.setMinimumSize(400, 300);

        // Set window-level AppUserModelID for single-instance window detection
        MemorySegment shellHwnd = MemorySegment.ofAddress(shell.handle);
        try {
            int appIdResult = Shell32.SetWindowAppUserModelID(shellHwnd, getAppUserModelID());
            if (appIdResult == 0) {
                log.trace("SetWindowAppUserModelID: hwnd=0x{}, appId={}, result=S_OK",
                        Long.toHexString(shell.handle), getAppUserModelID());
            } else if (appIdResult < 0) {
                log.warn("SetWindowAppUserModelID failed: hwnd=0x{}, appId={}, HRESULT=0x{}",
                        Long.toHexString(shell.handle), getAppUserModelID(), Integer.toHexString(appIdResult));
            } else {
                log.warn("SetWindowAppUserModelID failed: hwnd=0x{}, appId={}, errorCode={}",
                        Long.toHexString(shell.handle), getAppUserModelID(), appIdResult);
            }
        } catch (Exception e) {
            log.warn("SetWindowAppUserModelID exception: hwnd=0x{}, appId={}",
                    Long.toHexString(shell.handle), getAppUserModelID(), e);
        }

        // default window bounds
        initDefaults();

        /// /////////////////////////////////////

        this.toolbar = new BaseAppToolbar(this.appFontDataCfg.toFontData(), shell, iconCache);

        //Label label = new Label(toolbar.getSection(0), SWT.NONE);
        //label.setFont(toolbar.getFont());
        //label.setText("Font size test text: "+this.appFontDataCfg);

        contentArea = new Composite(shell, SWT.NONE);
        contentArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        contentArea.setLayout(new GridLayout(1, false));

        this.statusBar = new BaseAppStatusBar(shell, this.appFontDataCfg.toFontData());

    }

    protected void initAppMenu() {
        appMenu = new BaseAppMenu(shell);

        // Register tab producers (for potential future use)
        OptionsDlg.addTabProducer(this);
        loggingTabProducer = new LoggingTabProducer(loggingCfg, loggingClassLevels, () -> appClasses);
        OptionsDlg.addTabProducer(loggingTabProducer);

        // Wire Options menu items
        appMenu.getGeneralItem().addListener(SWT.Selection, e -> openGeneralOptions());
        appMenu.getLoggingItem().addListener(SWT.Selection, e -> openLoggingOptions());

        appMenu.getExitItem().addListener(SWT.Selection, e -> requestExit());

        appMenu.getSaveLayoutItem().addListener(SWT.Selection, e -> saveLayoutAndFrames());

    }

    protected void init(String[] args) {
        initArgsAndLogging(args);

        /// //////////////////////////////////

        ///////////////////////// Display

        // Set AppUserModelID before Display creation (required by SWT)
        // possibly causes inconsistent behavior
        //Display.setAppName(getAppUserModelID());


        // create display, shell, toolbar, status bar
        initUI();


        //////////////////////////

        enforceSingleInstance();


        //////////////// Cfg /////////////////

        this.loadCfg();

        toolbar.updateFont(getAppFontDataCfg().toFontData());
        statusBar.updateFont(getAppFontDataCfg().toFontData());

        ///////////////////////////////////////////
        // Restore window position with validation

        if (windowMaximized) {
            // For maximized: position on correct monitor, then maximize
            Monitor targetMonitor = Global_UI_Utils.getMonitorByIndex(display, windowMonitorIndex);
            shell.setBounds(targetMonitor.getClientArea());
            shell.setMaximized(true);
        } else {
            // For normal window: validate bounds, fallback to saved monitor if invalid
            Rectangle bounds = Global_UI_Utils.validateWindowBounds(display, windowBounds.toRectangle(), windowMonitorIndex);
            shell.setBounds(bounds);
        }

        initAppMenu();


        // Register AUMID for toast notifications with proper display name and icon

//        String toastIconPath = iconPath != null
//                ? getWorkingDirectory().resolve(iconPath).toAbsolutePath().toString()
//                : null;
//        WindowsNotification.setAppUserModelId(getAppUserModelID(), getAppName(), toastIconPath);


    }

    public void onShellOpen() {

    }

    public void run(String[] args) {

        try {

            // Set Per Monitor v2 DPI awareness before Display creation
            User32.SetProcessDpiAwarenessContext(User32.DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);

            init(args);

            if (startMinimized) {
                // Start hidden in tray
                hideToTray(this::restoreFromTray);
                log.info("Started minimized to tray");
            } else {
                shell.open();
                // Show persistent tray icon if configured
                if (alwaysShowTrayIcon) {
                    showPersistentTrayIcon();
                }

                onShellOpen();

                Control c = getDisplay().getFocusControl();
                log.info("Focused control: " + c.getParent());

            }

            // Event loop
            while (!getShell().isDisposed()) {
                try {
                    if (!getDisplay().readAndDispatch()) {
                        getDisplay().sleep();
                    }
                } catch (Exception e) {
                    log.error("Error in event loop: " + e.getMessage(), e);
                }
            }

            getDisplay().dispose();

            // Thread leak detection: check for lingering app threads
            checkForLingeringThreads();

        } catch (Throwable t) {
            // Log if logging is available
            try {
                log.error("App failed: {}", t.getMessage(), t);
            } catch (Throwable ignored) {
                // Logging not initialized yet
            }

            // Show error: dialog for GUI, stderr for console
            if (System.console() != null) {
                System.err.println("ERROR: " + t.getMessage());
                t.printStackTrace();
            } else {
                showStartupErrorDialog(t, args);
            }
            System.exit(1);
        }

    }

    public Display getDisplay() {
        return display;
    }

    public Shell getShell() {
        return shell;
    }

    /**
     * Show error dialog for startup failures (when no console is available).
     * Uses native Windows MessageBox instead of SWT (works even if SWT fails to initialize).
     * Copies diagnostic text to clipboard automatically.
     */
    public void showStartupErrorDialog(Throwable error, String[] args) {
        // Build diagnostic text
        StringBuilder sb = new StringBuilder();
        sb.append("Startup Error\n\n");
        sb.append(error.getMessage()).append("\n\n");

        // Stack trace up to first com.sodol class
        sb.append("─────────────────────────────────────────────\n");
        sb.append("Stack Trace (up to application code)\n");
        sb.append("─────────────────────────────────────────────\n");
        sb.append(error.getClass().getName()).append(": ").append(error.getMessage()).append("\n");
        for (StackTraceElement frame : error.getStackTrace()) {
            sb.append("    at ").append(frame).append("\n");
            if (frame.getClassName().startsWith("com.sodol")) {
                break;
            }
        }
        sb.append("\n");

        sb.append("─────────────────────────────────────────────\n");
        sb.append("Diagnostic Information\n");
        sb.append("─────────────────────────────────────────────\n");
        sb.append("Executable:         ").append(System.getProperty("launcher.cmdline")).append("\n");
        sb.append("Current directory:  ").append(System.getProperty("user.dir")).append("\n");
        sb.append("Java version:       ").append(System.getProperty("java.version")).append("\n");
        sb.append("Build:              ").append(BuildNumber.VALUE).append("\n");
        sb.append("Parent process tree: " + ParentProcessTree.getProcessTree());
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

    /// /////////// Shell Listener


    @Override
    public void shellActivated(ShellEvent e) {


    }

    /**
     * Called when app is about to close. Override to add async exit logic.
     * BaseApp overrides this to query subapps before allowing exit.
     */
    protected void onAppClose() {
        // Default: proceed immediately
        actuallyClose();
    }

    protected void saveLayoutAndFrames() {
        // Override in BaseApp to save layout and pinned frames
    }

    @Override
    public void shellClosed(ShellEvent e) {
        // Minimize to tray if configured (and not force exit)
        if (!forceExit && minimizeOnClose) {
            e.doit = false;
            hideToTray(this::restoreFromTray);
            log.debug("Close intercepted, hiding to tray");
            return;
        }

        // Exiting — prevent immediate close, delegate to onAppClose
        e.doit = false;
        onAppClose();
    }

    /**
     * Actually close the application. Called after all subapps approve exit.
     * Saves window state, disposes resources, and calls shell.dispose().
     */
    protected void actuallyClose() {
        log.info("Application closing");

        // Save window state
        windowMaximized = shell.getMaximized();
        if (!windowMaximized) {
            windowBounds.fromRectangle(shell.getBounds());
        }

        // Save which monitor the window is on
        Monitor windowMonitor = Global_UI_Utils.findMonitorForBounds(display, shell.getBounds());
        if (windowMonitor == null) {
            windowMonitor = display.getPrimaryMonitor();
        }
        windowMonitorIndex = Global_UI_Utils.getMonitorIndex(display, windowMonitor);

        this.saveCfg();
        iconCache.disposeAll();
        AppLogger.shutdown();
        shell.dispose();
    }

    @Override
    public void shellDeactivated(ShellEvent e) {

    }

    @Override
    public void shellDeiconified(ShellEvent e) {

    }

    @Override
    public void shellIconified(ShellEvent e) {
        if (minimizeToTray) {
            e.doit = false; // Cancel minimize
            hideToTray(this::restoreFromTray);
            log.debug("Minimize intercepted, hiding to tray");
        }
    }

    // =========================================================================
    // OptionsDlgTabProducer implementation
    // =========================================================================

    @Override
    public String getOptionsDlgTabName() {
        return "General";
    }

    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        return CfgEditUtils.generateUIFromCfg(parent, "General", this);
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        cfgUI.apply();
        // Update fonts on toolbar and status bar
        FontData appFont = appFontDataCfg.toFontData();
        toolbar.updateFont(appFont);
        statusBar.updateFont(appFont);
    }

    /**
     * Open the General Options dialog.
     */
    protected void openGeneralOptions() {
        OptionsDlg dialog = new OptionsDlg(shell, this);
        if (dialog.open()) {
            this.saveCfg();
            log.info("General options saved");
        }
    }

    /**
     * Open the Logging Options dialog.
     */
    protected void openLoggingOptions() {
        openLoggingOptions(null);
    }

    /**
     * Open the Logging Options dialog with an optional initial filter.
     */
    public void openLoggingOptions(String initialFilter) {
        if (initialFilter != null) {
            loggingTabProducer.setInitialFilter(initialFilter);
        }
        OptionsDlg dialog = new OptionsDlg(shell, loggingTabProducer);
        if (dialog.open()) {
            loggingCfg.saveCfg();
            saveLoggingClassLevels();
            initLoggingStage2(); // Apply new logging levels
            log.info("Logging options saved");
        }
    }

    /////////////////////////////// Tray

    /**
     * Show persistent tray icon (always visible, even when window is shown).
     */
    protected void showPersistentTrayIcon() {
        if (trayIconManager == null) {
            trayIconManager = new TrayIconManager(display, shell, appIcon, getAppName(),
                    this::bringToFront, this::requestExit);
        }
        trayIconManager.show();
        this.trayItem = trayIconManager.getTrayItem();
        log.debug("Persistent tray icon shown");
    }

    /**
     * Hide persistent tray icon.
     */
    protected void hidePersistentTrayIcon() {
        if (trayIconManager != null && shell.isVisible()) {
            trayIconManager.hide();
            trayIconManager = null;
            trayItem = null;
            log.debug("Persistent tray icon hidden");
        }
    }

    /**
     * Bring window to front (for persistent tray icon click).
     */
    private void bringToFront() {
        if (!shell.isVisible()) {
            restoreFromTray();
        } else {
            shell.forceActive();
        }
        clearCriticalState();
    }

    /**
     * Exit for real: File > Exit, the tray menu, the debug API and subapps all come here.
     * Bypasses minimize-on-close; the shell's close handler then runs the normal exit sequence.
     */
    public void requestExit() {
        forceExit = true;
        if (shell != null && !shell.isDisposed()) {
            shell.close();
        }
    }

    public void hideToTray(Runnable onRestore) {
        // Use TrayIconManager for enhanced functionality (badge, force-visible)
        if (trayIconManager == null) {
            trayIconManager = new TrayIconManager(display, shell, appIcon, getAppName(),
                    onRestore, this::requestExit);
            trayIconManager.show();
        }
        // If already showing (persistent mode), just hide the window
        this.trayItem = trayIconManager.getTrayItem();
        log.debug("TrayIconManager trayItem={}", trayItem);
        shell.setVisible(false);
        log.debug("Shell hidden");
    }

    /**
     * Restore window from tray.
     */
    public void restoreFromTray() {
        log.debug("restoreFromTray() called");
        shell.setVisible(true);
        shell.setMinimized(false);
        shell.layout(true, true);
        shell.forceActive();

        // Only dispose tray icon if NOT in persistent mode
        if (!alwaysShowTrayIcon) {
            if (trayIconManager != null) {
                log.debug("Hiding TrayIconManager");
                trayIconManager.hide();
                trayIconManager = null;
                trayItem = null;
                log.debug("TrayIconManager hidden and cleared");
            } else if (this.trayItem != null) {
                log.debug("Disposing trayItem={}", this.trayItem);
                this.trayItem.dispose();
                this.trayItem = null;
                log.debug("trayItem disposed and cleared");
            }
        }
        log.debug("Window restored from tray");
    }

    /////////////////////////////// Tray Badge and Force-Visible

    /**
     * Set a badge overlay on the tray icon.
     * Only works when window is minimized to tray.
     */
    protected void setTrayBadge(TrayIconManager.BadgeType badge) {
        if (trayIconManager != null) {
            trayIconManager.setBadge(badge);
        }
    }

    /**
     * Clear any badge from the tray icon.
     */
    protected void clearTrayBadge() {
        if (trayIconManager != null) {
            trayIconManager.clearBadge();
        }
    }

    /**
     * Force the tray icon to be visible in the notification area.
     * Uses ITrayNotify::SetPreference (undocumented Windows API).
     */
    protected void setTrayForceVisible(boolean visible) {
        if (trayIconManager != null) {
            trayIconManager.setForceVisible(visible);
        }
    }

    /////////////////////////////// Toast Notifications

    /**
     * Show a toast notification (Windows 10+ Action Center).
     */
    protected void showWindowsNotification(String title, String message, WindowsNotification.Type type) {
        WindowsNotification.show(title, message, type);
    }

    /////////////////////////////// High-Level Notification API

    /**
     * Show a Windows notification (toast).
     * Simple wrapper for showing INFO-level toast notifications.
     */
    protected void showNotification(String title, String message) {
        WindowsNotification.showInfo(title, message);
    }

    /**
     * Show a critical notification with full attention-grabbing behavior:
     * - Shows ERROR toast notification
     * - Sets red badge on tray icon
     * - Forces tray icon visible
     * <p>
     * The critical state auto-clears when user restores the window.
     */
    protected void showCriticalNotification(String title, String message) {
        WindowsNotification.showError(title, message);
        setTrayBadge(TrayIconManager.BadgeType.DOT_RED);
        setTrayForceVisible(true);
        criticalState = true;
    }

    /**
     * Clear critical notification state (badge, force-visible).
     * Called automatically when window is restored.
     */
    private void clearCriticalState() {
        if (criticalState) {
            clearTrayBadge();
            setTrayForceVisible(false);
            criticalState = false;
            log.debug("Critical state cleared");
        }
    }

    /////////////////////////////// Thread Leak Detection

    /**
     * Check for lingering threads after display disposal.
     * Logs ERROR for any thread with com.sodol in its stack trace.
     */
    protected void checkForLingeringThreads() {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }

        ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();
        ThreadInfo[] allThreads = threadMXBean.dumpAllThreads(true, true);

        for (ThreadInfo info : allThreads) {
            if (info == null) continue;

            // Check if any stack frame contains com.sodol
            boolean hasSodolFrame = false;
            for (StackTraceElement frame : info.getStackTrace()) {
                if (frame.getClassName().contains("com.sodol")) {
                    hasSodolFrame = true;
                    break;
                }
            }

            if (hasSodolFrame) {
                StringBuilder sb = new StringBuilder();
                sb.append("LINGERING THREAD: ").append(info.getThreadName());
                sb.append(" (id=").append(info.getThreadId()).append(")");

                // Check if it's a DSThread and get owner info
                DSThread dsThread = DSThread.findDSThreadById(info.getThreadId());
                if (dsThread != null) {
                    sb.append("\n  Owner Subapp: ").append(dsThread.getOwnerSubapp().getClass().getSimpleName());
                    if (dsThread.getOwnerFrame() != null) {
                        sb.append("\n  Owner Frame: ").append(dsThread.getOwnerFrame().getTitle());
                    }
                }

                sb.append("\n  Stack:");
                for (StackTraceElement frame : info.getStackTrace()) {
                    sb.append("\n    at ").append(frame);
                }

                log.error(sb.toString());
            }
        }
    }

    /////////////////////////////// Single Instance

    /**
     * Enforce single instance for GUI apps using AppUserModelID for window finding.
     * Overrides the CLI version which uses title prefix matching.
     */
    @Override
    protected void enforceSingleInstance() {
        String className = this.getClass().getName();
        String wdSanitized = sanitizePathForMutex(getWorkingDirectory());

        String mutexName = "Global\\" + className.replace('.', '_') + "_" + wdSanitized;

        // GUI apps use AppUserModelID for reliable window finding
        checkSingleInstance(mutexName, getAppUserModelID(), true);
    }

    public IconCache getIconCache() {
        return iconCache;
    }

    public TrayItem getTrayItem() {
        return trayItem;
    }

    public BaseAppToolbar getToolbar() {
        return toolbar;
    }

    public BaseAppStatusBar getStatusBar() {
        return statusBar;
    }

    public FontDataCfg getAppFontDataCfg() {
        return appFontDataCfg;
    }

    public FontDataCfg getDefaultEditorFontDataCfg() {
        return defaultEditorFontDataCfg;
    }

    public FontDataCfg getDefaultMonospacedFontDataCfg() {
        return defaultMonospacedFontDataCfg;
    }

    public BaseAppMenu getAppMenu() {
        return appMenu;
    }

    public double getDpiScaleX() {
        return dpiScaleX;
    }

    public double getDpiScaleY() {
        return dpiScaleY;
    }

    public DebugApiServer getDebugApiServer() {
        return debugApiServer;
    }

    public DebugCursor getDebugCursor() {
        return debugCursor;
    }

    public DebugCursorImage getDebugCursorImage() {
        return debugCursorImage;
    }
}
