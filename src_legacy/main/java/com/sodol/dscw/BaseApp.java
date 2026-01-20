package com.sodol.dscw;

import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.AppSettingsJson;
import com.sodol.dscw.subapps.defaultsubapp.*;

import java.nio.file.Path;
import com.sodol.dscw.options_dlg.AppOptionsDlg;
import com.sodol.dscw.ui.IconCache;
import com.sodol.infra.AppLogger;
import com.sodol.dscw.debug_api.DebugApiServer;
import com.sodol.infra.DebugCursor;
import com.sodol.infra.DebugCursorImage;
import com.sodol.infra.ErrorCollector;
import com.sodol.infra.windows.User32;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.events.ShellEvent;
import org.eclipse.swt.events.ShellListener;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.*;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.custom.StyledText;

import java.awt.*;
import java.lang.invoke.MethodHandles;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;

/**
 * DSBaseApp — base application for SWT desktop apps.
 *
 * This class handles lifecycle and wiring only.
 * All methods which can be considered "Utility" go to 
 *
 * CRITICAL: NO PRIVATE FIELDS OR METHODS IN THIS PROJECT. PROTECTED OR HIGHER.
 *
 * <h2>DSCW SWT MODIFICATIONS</h2>
 *
 * <h3>StyledTextRenderer Disposed Font Diagnostic (2026-01-07)</h3>
 * <p>
 * <b>File:</b> org.eclipse.swt.custom.StyledTextRenderer
 * </p>
 * <p>
 * <b>Problem:</b> When a disposed font is passed to TextLayout.setFont(), SWT throws
 * "Argument not valid" with no information about which StyledText or ContentFrame
 * has the problem. This makes debugging font lifecycle issues nearly impossible.
 * </p>
 * <p>
 * <b>Solution:</b> Added diagnostic logging before each setFont(regularFont) call.
 * When a disposed font is detected, logs:
 * <ul>
 *   <li>The StyledText widget reference</li>
 *   <li>The owning ContentFrame (id and title via reflection)</li>
 *   <li>The full widget parent hierarchy path</li>
 * </ul>
 * </p>
 * <p>
 * <b>Changes made:</b>
 * <ul>
 *   <li>Added SLF4J logger to StyledTextRenderer</li>
 *   <li>Added findContentFrameInfo() helper method using reflection</li>
 *   <li>Added disposed font checks before 3 setFont(regularFont) calls</li>
 * </ul>
 * </p>
 * <p>
 * Look for "DSCW ADDITION" comments in StyledTextRenderer.java for details.
 * </p>
 */

public class BaseApp extends BaseApp_Foundation implements ShellListener {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected boolean forceExit = false;

    Composite contentArea;
    //protected DSLayout layout;

    protected static BaseApp app;

    protected BaseApp() {
        app = this;
    }

/*
    public static BaseApp get() {
        return app;
    }
*/

    protected void initUI() {
        System.setProperty("swt.library.path", getWorkingDirectory()+"/data/swt_dlls");

        this.display = new Display();

        Rectangle r = getDefaultWindowBounds(display);

        this.defaultSubappSettings = new DefaultSubappSettings(this, r.x, r.y, r.width, r.height);
        AppSettings2.load(defaultSubappSettings);

        createShell();

        shell.setBounds(defaultSubappSettings.getWindowBounds());

        // Set up the layout
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        shell.setLayout(layout);

        /// ///////////////////////////

        this.appFont = createFont(getDisplay());

        shell.addShellListener(this);

        this.iconCache = new IconCache(this);

        createToolbar(shell);

        contentArea = new Composite(shell, SWT.BORDER);
        contentArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        // Add this line - the Composite needs a layout!
        contentArea.setLayout(new GridLayout(1, false));


        createStatusBar(shell);
        createMenu();

        // Load icon from apps.json based on main class
        String iconPath = ProjectApps.getIconPathForClass(this.getClass().getName());
        Image[] appIcons = null;
        if (iconPath != null) {
            appIcons = iconCache.loadIcons(getDisplay(), getWorkingDirectory().resolve(iconPath));
        }
        if (appIcons == null || appIcons.length == 0) {
            // Fallback to default
            appIcons = getIconCache().get(IconCache.APP);
        }
        if (appIcons != null && appIcons.length > 0) {
            shell.setImages(appIcons);
            this.appIcon = appIcons[0];
        }

        // Window state restored later in initPostUi() after settings are loaded

        // Initialize global FrameManager (creates staging internally)
        //FrameManager frameManager = new FrameManager();
        initFrameManager(new DSPanel(getShell(), PanelName.STAGING, this));
        //setFrameManager(frameManager);

        // Initialize toolbar controls that depend on FrameManager
        getToolbar().onFrameManagerReady();

    }

    protected DSBaseAppToolbar createToolbar(Composite parent) {
        this.toolbar = new DSBaseAppToolbar(this, parent, 4);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        return toolbar;
    }

/*
    protected static int calculateFontHeight() {
        Shell shell = getShell();
        Font appFont = getAppFont();

        // Use a temporary shell if main shell not yet created
        Shell tempShell = shell != null ? shell : new Shell(getDisplay());
        GC gc = new GC(tempShell);
        if (appFont != null) {
            gc.setFont(appFont);
        }
        int height = gc.getFontMetrics().getHeight();
        gc.dispose();
        if (shell == null) {
            tempShell.dispose();
        }
        log.trace("Font height: {}", height);
        return height;
    }
*/

    /**
     * Create the status bar. Subclasses can override to customize.
     * @param parent The shell
     */
    protected DSBaseAppStatusBar createStatusBar(Composite parent) {
        this.statusBar = new DSBaseAppStatusBar(parent, 3, this);
        GridData sbData = new GridData(SWT.FILL, SWT.BOTTOM, true, false);
        sbData.heightHint = appFont.getFontData()[0].getHeight() + 4;
        statusBar.setLayoutData(sbData);

        return statusBar;
/*
        if (isDemoMode()) {
            demoContent.populateStatusBar(statusBar, buildNumber);
        }
*/
    }

    protected void createMenu() {
        this.menu = new DSBaseAppMenu(this);
        getMenu().getOptionsItem().addListener(SWT.Selection, this::onOptions);
        getMenu().getExitItem().addListener(SWT.Selection, this::onExit);
    }

    protected void onOptions(org.eclipse.swt.widgets.Event e) {
        AppOptionsDlg dialog = new AppOptionsDlg(
            getShell(),
            this,
            getDebugSettings(),
            getWorkingDirectory()
        );
        dialog.open();
    }

    protected void onExit(org.eclipse.swt.widgets.Event e) {
        exitApplication();
    }

    protected void initPostUi() {
        // Initialize subapps (after UI exists so constructors can create toolbar/menu items)
        initializeEnabled();

        // Restore window state now that settings are loaded
        restoreWindowState();

        // Restore layout from settings (before restoreFrames so frames route to correct layout)
        restoreLayout();
        getToolbar().updateLayoutCombo();

        /*
        logic of restoring frames on startup. Should be
  like this. 2 cases: if the non-gitted settings file does not exist, go through
  all existing frames (they should be created by subapps and be in staging). If
  the panel is pinned by default, then its routed to its default panel. 2nd
  case: if the settings file exist, go through all persisted frame records. If
  frame belongs to disabled subapp, the record is removed from the settings. If
  subapp is enabled, the frame is pinned and routed to the specified panel and
  tab. When a frame is pinned or unpinned at runtime, it's saved to the
  settings. On close, all frames which are pinned parsisted to the settings.

          during the same cycle: if it is a "dynamic frame" which
  can be derived from the fact its not in staging, subapp manager calls the
  subapp and gives the info. after its created, subapp manager pins it to the
  given panel and tab.

         */

        restoreFrames();

        // Restore selected tabs per panel
        getFrameManager().restoreSelectedTabs(getDefaultSubappSettings().getSelectedTabs());

        // Fresh start: show AppInfoFrame (not pinned, so not handled by restoreFrames)
        if (AppSettings2.isFreshStart()) {
            showAndActivate(
                FrameId.of(DefaultSubapp.class, AppInfoFrame.class, "singleton"));
        }

        // Create debug cursor image at startup (static resource)
        this.debugCursorImage = new DebugCursorImage();
        debugCursorImage.create();

        // Create debug cursor (not activated yet - toolbar checkbox controls this)
        this.debugCursor = new DebugCursor(this, debugCursorImage);

        // Note: MCP server auto-start is now handled by McpServerGenericSubapp

        log.info("Startup complete");
    }

    protected void init(String[] args) {
        initPreUI(args);
        initUI();
        initPostUi();
    }

    public String getAppName() {
        return this.getClass().getSimpleName();
    }

    protected void initPreUI(String[] args) {

        try {

            initPreLogging(args);

            // Stage 0: In-memory logging (no output) - captures logs before file logging is ready
            AppLogger.initializeInMemoryOnly();

            // Compute app-specific settings paths from full class name
            String appClassName = this.getClass().getName();
            Path dataRuntimePath = getWorkingDirectory().resolve("data_runtime");

            // Initialize JSON settings backend (before SQLite, for logging config)
            Path jsonSettingsPath = dataRuntimePath.resolve(appClassName + "_settings_json");
            AppSettingsJson.init(jsonSettingsPath);

            // Load logging settings from JSON
            LoggingSettings loggingSettings = AppSettingsJson.load(new LoggingSettings());
            ClassLogLevelsSettings classLevels = AppSettingsJson.load(new ClassLogLevelsSettings());

            // Initialize logging with JSON settings
            initLoggingStage1(args);
            initLoggingStage2(loggingSettings, classLevels);

            // Initialize settings database (logging now available for debugging)
            Path settingsDbPath = dataRuntimePath.resolve(appClassName + "_settings.db");
            AppSettings2.init(settingsDbPath);

            // Initialize AppsConfig with working directory (needed for icon loading)
            ProjectApps.init(getWorkingDirectory());

        } catch (Throwable e) {
            // Show error: dialog for GUI, stderr for console
            if (System.console() != null) {
                System.err.println("ERROR: " + e.getMessage());
                e.printStackTrace();
            } else {
                showStartupErrorDialog(e.getMessage(), args);
            }
            System.exit(1);
        }

        scanClasses();

        //////////// DPI

        try {
            GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getDefaultScreenDevice()
                    .getDefaultConfiguration();
            dpiScaleX = gc.getDefaultTransform().getScaleX();
            dpiScaleY = gc.getDefaultTransform().getScaleY();
            log.info("DPI scaling factors: x={}, y={}", dpiScaleX, dpiScaleY);
        } catch (Exception e) {
            log.warn("Failed to get DPI scaling, using 1.0: {}", e.getMessage());
        }

        // Create error collector for alert system
        this.errorCollector = new ErrorCollector();

        // Create debug API server (always created, only started if flag not set)

        this.debugApiServer = new DebugApiServer(this);
        //debugApiServer.setDpiScale(dpiScaleX, dpiScaleY);

        if (!isNoDebugApiFlag()) {
            debugApiServer.start();
        }

        enforceSingleInstance();
    }


    public void run(String[] args) {

        try {

            // Set Per Monitor v2 DPI awareness before Display creation
            User32.SetProcessDpiAwarenessContext(User32.DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);

            init(args);

            // Check start minimized setting
            if (getDefaultSubappSettings().isStartMinimized()) {
                // Start hidden in tray
                hideToTray(this::restoreFromTray);
                log.info("Started minimized to tray");
            } else {
                getShell().open();
            }

            // Event loop
            while (!getShell().isDisposed()) {
                try {
                    if (!getDisplay().readAndDispatch()) {
                        getDisplay().sleep();
                    }
                } catch (IllegalArgumentException | SWTException e) {
                    e.printStackTrace();
                    log.error("Error in event loop: "+e.getMessage(), e);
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
                showStartupErrorDialog(t.getMessage(), args);
            }
            System.exit(1);
        }

    }

    /**
     * Called on application close.
     */
    protected void onClose() {
        log.info("Application closing");

        // Deactivate debug cursor if active
        if (getDebugCursor() != null) {
            getDebugCursor().deactivate();
        }

        // Dispose debug cursor image (static resource)
        if (getDebugCursorImage() != null) {
            getDebugCursorImage().dispose();
        }

        getDebugApiServer().stop();

        // Update window position in settings before saving
        saveWindowState();

        // Save current layout weights and persist to database
        getFrameManager().getLayout().saveWeights();
        AppSettings2.save(getFrameManager().getLayout());

        // Collect pinned frames before saving settings
        getFrameManager().collectPinnedFrames(getDefaultSubappSettings().getPinnedFrames());

        // Collect selected tabs before saving settings
        getFrameManager().collectSelectedTabs(getDefaultSubappSettings().getSelectedTabs());

        // Save all settings via DefaultSubapp cascade
        saveSubapp();

        // Save subapp frame states, then stop all subapps
        saveFrameStates();
        stopSubapps();

/*
        if (demoContent != null) {
            demoContent.dispose();
        }
*/

        if (getTrayItem() != null) {
            getTrayItem().dispose();
        }

        IconCache.disposeAll();

        // Close settings database
        AppSettings2.close();

        // Log dispose queue size at exit
        DisposeQueue.logAndClear();

        AppLogger.shutdown();
    }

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
                        sb.append("\n  Owner Frame: ").append(dsThread.getOwnerFrame().getId());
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


    @Override
    public void shellActivated(ShellEvent e) {
        // Dispose tray icon if window was activated while hidden to tray
        if (trayItem != null && !trayItem.isDisposed()) {
            trayItem.dispose();
            trayItem = null;
        }
    }

    @Override
    public void shellClosed(ShellEvent e) {
        // If doit=false, the low-level SWT.Close listener intercepted and hid to tray
        if (!e.doit) {
            log.debug("shellClosed: e.doit=false, skipping onClose()");
            return;
        }
        onClose();
    }

    @Override
    public void shellDeactivated(ShellEvent e) {
    }

    @Override
    public void shellDeiconified(ShellEvent e) {
    }

    @Override
    public void shellIconified(ShellEvent e) {
        // Tray intercept handled by low-level SWT.Iconify listener in createShell()
    }

    /**
     * Exit application. Bypasses minimize-to-tray intercept.
     * Called by File→Exit menu.
     */
    @Override
    protected void exitApplication() {
        forceExit = true;
        getShell().close();
    }

    /**
     * Check if force exit flag is set.
     * Used by low-level SWT.Close listener to bypass tray intercept.
     */
    @Override
    public boolean isForceExit() {
        return forceExit;
    }

    public FrameManagerAbstract getFrameManager() {
        return this;
    }



    // This is THE ONLY PLACE where the DSBaseApp should know about SPECIFIC subapps. Subclasses of DSBaseApp may coordinate subapps differently.
    public boolean isSubAppEnabledByDefault(Class clazz) {
        if (clazz == DefaultSubapp.class) return true;
        return false;
    }

    @Override
    public Composite getContentArea() {
        return contentArea;
    }

    protected void testUI(String[] args) {
        initPreUI(args);

        System.setProperty("swt.library.path", getWorkingDirectory()+"/data/swt_dlls");

        Shell shell = createShell();

        shell.open();

        // Set up the layout
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        layout.verticalSpacing = 0;
        shell.setLayout(layout);

        /// ///////////////////////////

        this.appFont = createFont(getDisplay());

        shell.addShellListener(this);

        Composite toolbar = createToolbar(shell);
        toolbar.setVisible(true);

        contentArea = new Composite(shell, SWT.BORDER);
        contentArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        // Add this line - the Composite needs a layout!
        contentArea.setLayout(new GridLayout(1, false));

        Button button = new Button(contentArea, SWT.PUSH);
        button.setText("Click Me");
        button.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, false, false));
        button.setVisible(true);

        // StyledText for testing
        StyledText styledText = new StyledText(contentArea, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
        styledText.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        styledText.setFont(appFont);
        styledText.setText("Test styled text content\nLine 2\nLine 3");

        Composite statusBar = createStatusBar(shell);
        statusBar.setVisible(true);

        while (!getShell().isDisposed()) {
            if (!getDisplay().readAndDispatch()) {
                getDisplay().sleep();
            }
        }

        getDisplay().dispose();

    }



    // must be the last
    public static void main(String[] args) {
        new BaseApp().run(args);
        //new DSBaseApp().testUI(args);
    }

    @Override
    public SubappManager getSubappManager() {
        return this;
    }

    @Override
    public App getApp() {
        return this;
    }

    @Override
    public void createFrameInteractive(Subapp subapp) {

    }

    @Override
    public Class<? extends Subapp> getDefaultSubappClasss() {
        return DefaultSubapp.class;
    }
}