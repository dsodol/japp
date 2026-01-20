package com.sodol.dscw;

import com.sodol.dscw.subapps.claude.ClaudeSubapp;
import com.sodol.dscw.subapps.defaultsubapp.DefaultSubapp;
import com.sodol.dscw.subapps.defaultsubapp.DefaultSubappSettings;
import com.sodol.dscw.subapps.far.FarSubapp;
import com.sodol.dscw.subapps.file_viewer.FileViewerSubapp;
import com.sodol.dscw.subapps.gitgui.GitGuiSubapp;
import com.sodol.dscw.subapps.gitwatch.GitWatchSubapp;
import com.sodol.dscw.subapps.headlessrider.HeadlessRiderSubapp;
import com.sodol.dscw.subapps.kleopatra.KleopatraSubapp;
import com.sodol.dscw.subapps.mayak.MayakSubapp;
import com.sodol.dscw.subapps.redaktor.RedaktorMcpSubapp;
import com.sodol.dscw.subapps.terminal.TerminalSubapp;
import com.sodol.dscw.subapps.texteditor.TextEditorSubapp;
import com.sodol.dscw.debug_api.DebugApiServer;
import com.sodol.infra.DebugCursor;
import com.sodol.infra.DebugCursorImage;
import com.sodol.infra.DebugSettings;
import com.sodol.infra.ErrorCollector;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TrayItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.List;

public class Globals {

    public static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");


    /*
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static BaseApp baseApp;

    private static Path workingDirectory;
    private static String buildNumber;

    private static String appName;

    // UI
    private static Display display;
    private static Shell shell;
    private static Font appFont;
    private static int fontHeight;

    private static Class appClass;

    // System tray
    private static TrayItem trayItem;
    private static Image appIcon;

    // UI components
    private static DSBaseAppToolbar toolbar;
    private static DSBaseAppStatusBar statusBar;

    // Command-line flags
    private static boolean noDebugApiFlag = false;

    // Debug cursor overlay
    private static DebugCursorImage debugCursorImage;
    private static DebugCursor debugCursor;

    private static DebugSettings debugSettings;

    private static String settingsGittedFileName;
    private static String settingsNonGittedFileName;

    // Cached class list for log level configuration
    private static List<String> sodolClasses;

    private static DebugApiServer debugApiServer;

    private static ErrorCollector errorCollector;

    private static int appFontHeight;

    // Chat input font (shared, managed like appFont)
    private static Font chatInputFont;

    private static FrameManager frameManager;

    private static DSBaseAppMenu menu;

    private static SubappManager subappManager;

    private static SubappInfo[] knownSubApps = {
        new SubappInfo(DefaultSubapp.class, "Default", "Core application frames", false),
        new SubappInfo(ClaudeSubapp.class, "Claude", "Claude.ai browser instances"),
        new SubappInfo(TextEditorSubapp.class, "Text Editor", "Simple text file editor"),
        new SubappInfo(FileViewerSubapp.class, "File Viewer", "View files with rendering for HTML, Markdown, and images"),
        new SubappInfo(HeadlessRiderSubapp.class, "Headless Rider", "Claude Code chat client"),
        new SubappInfo(KleopatraSubapp.class, "Kleopatra", "Claude API chat client"),
        new SubappInfo(RedaktorMcpSubapp.class, "Redaktor", "Sandboxed file listing MCP server"),
        new SubappInfo(MayakSubapp.class, "Mayak", "MCP proxy server"),
        new SubappInfo(GitGuiSubapp.class, "Git GUI", "Local git changes viewer"),
        new SubappInfo(GitWatchSubapp.class, "Git Watch", "Auto-commit file changes"),
        new SubappInfo(TerminalSubapp.class, "Terminal", "Windows terminal emulator"),
        new SubappInfo(FarSubapp.class, "Far", "Dual-panel file manager with terminal")
    };

    // DPI scaling factors
    private static double dpiScaleX = 1.0;
    private static double dpiScaleY = 1.0;

    // Mayak proxy defaults (shared by all subapps)
    public static final String MAYAK_URL_DEFAULT = "http://192.168.1.17:8080";
    public static final String MAYAK_SECRET_DEFAULT = "mayak-secret-change-me";

    // Standard timestamp format for database storage (local time, no timezone)
    public static final DateTimeFormatter TIMESTAMP_FORMAT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    public static double getDpiScaleX() { return dpiScaleX; }
    public static double getDpiScaleY() { return dpiScaleY; }
    public static void setDpiScale(double scaleX, double scaleY) {
        dpiScaleX = scaleX;
        dpiScaleY = scaleY;
    }

    public static Path getWorkingDirectory() {
        return workingDirectory;
    }

    public static void setWorkingDirectory(Path workingDirectory) {
        this.getApp().workingDirectory = workingDirectory;
    }

    public static String getBuildNumber() {
        return buildNumber;
    }

    public static void setBuildNumber(String buildNumber) {
        this.getApp().buildNumber = buildNumber;
    }

    public static Display getDisplay() {
        return display;
    }

    public static void setDisplay(Display display) {
        this.getApp().display = display;
    }

    public static Shell getShell() {
        return shell;
    }

    public static void setShell(Shell shell) {
        this.getApp().shell = shell;
    }

    public static Font getAppFont() {
        return appFont;
    }

    protected static int calculateFontHeight() {
        Shell shell = this.getApp().getShell();
        Font appFont = this.getApp().getAppFont();

        // Use a temporary shell if main shell not yet created
        Shell tempShell = shell != null ? shell : new Shell(this.getApp().getDisplay());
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


    public static void setAppFont(Font appFont) {
        this.getApp().appFont = appFont;
        this.getApp().appFontHeight = calculateFontHeight();
    }

    public static int getFontHeight() {
        return fontHeight;
    }

    public static void setFontHeight(int fontHeight) {
        this.getApp().fontHeight = fontHeight;
    }

    public static Class getAppClass() {
        return appClass;
    }

    public static void setAppClass(Class appClass) {
        this.getApp().appClass = appClass;
    }

    public static TrayItem getTrayItem() {
        return trayItem;
    }

    public static void setTrayItem(TrayItem trayItem) {
        this.getApp().trayItem = trayItem;
    }

    public static Image getAppIcon() {
        return appIcon;
    }

    public static void setAppIcon(Image appIcon) {
        this.getApp().appIcon = appIcon;
    }

    public static DSBaseAppToolbar getToolbar() {
        return toolbar;
    }

    public static void setToolbar(DSBaseAppToolbar toolbar) {
        this.getApp().toolbar = toolbar;
    }

    public static DSBaseAppStatusBar getStatusBar() {
        return statusBar;
    }

    public static void setStatusBar(DSBaseAppStatusBar statusBar) {
        this.getApp().statusBar = statusBar;
    }

    public static boolean isNoDebugApiFlag() {
        return noDebugApiFlag;
    }

    public static void setNoDebugApiFlag(boolean noDebugApiFlag) {
        this.getApp().noDebugApiFlag = noDebugApiFlag;
    }

    public static DebugCursorImage getDebugCursorImage() {
        return debugCursorImage;
    }

    public static void setDebugCursorImage(DebugCursorImage debugCursorImage) {
        this.getApp().debugCursorImage = debugCursorImage;
    }

    public static DebugCursor getDebugCursor() {
        return debugCursor;
    }

    public static void setDebugCursor(DebugCursor debugCursor) {
        this.getApp().debugCursor = debugCursor;
    }

    public static String getAppName() {
        return appName;
    }

    public static void setAppName(String appName) {
        this.getApp().appName = appName;
    }

    public static DebugSettings getDebugSettings() {
        return debugSettings;
    }

    public static void setDebugSettings(DebugSettings debugSettings) {
        this.getApp().debugSettings = debugSettings;
    }

    public static String getSettingsGittedFileName() {
        return settingsGittedFileName;
    }

    public static void setSettingsGittedFileName(String settingsGittedFileName) {
        this.getApp().settingsGittedFileName = settingsGittedFileName;
    }

    public static String getSettingsNonGittedFileName() {
        return settingsNonGittedFileName;
    }

    public static void setSettingsNonGittedFileName(String settingsNonGittedFileName) {
        this.getApp().settingsNonGittedFileName = settingsNonGittedFileName;
    }

    public static Path getSettingsGittedPath() {
        return workingDirectory.resolve("data").resolve(settingsGittedFileName);
    }

    public static Path getSettingsNonGittedPath() {
        return workingDirectory.resolve("data_runtime").resolve(settingsNonGittedFileName);
    }

    public static List<String> getSodolClasses() {
        return sodolClasses;
    }

    public static void setSodolClasses(List<String> sodolClasses) {
        this.getApp().sodolClasses = sodolClasses;
    }

    public static DebugApiServer getDebugApiServer() {
        return debugApiServer;
    }

    public static void setDebugApiServer(DebugApiServer debugApiServer) {
        this.getApp().debugApiServer = debugApiServer;
    }

    public static ErrorCollector getErrorCollector() {
        return errorCollector;
    }

    public static void setErrorCollector(ErrorCollector errorCollector) {
        this.getApp().errorCollector = errorCollector;
    }

    public static BaseApp getDsBaseApp() {
        return baseApp;
    }

    public static void setDsBaseApp(BaseApp baseApp) {
        this.getApp().baseApp = baseApp;
    }

    public static int getAppFontHeight() {
        return appFontHeight;
    }

    public static Font getChatInputFont() {
        return chatInputFont;
    }

    public static void setChatInputFont(Font chatInputFont) {
        this.getApp().chatInputFont = chatInputFont;
    }


    public static Composite getStaging() {
        return frameManager.getStaging();
    }

    public static void setMenu(DSBaseAppMenu menu) {
        this.getApp().menu = menu;
    }

    public static DSBaseAppMenu getMenu() {
        return menu;
    }

    public static SubappInfo[] getKnownSubApps() {
        return knownSubApps;
    }

    public static <T extends Subapp> T getSubappByType(Class<T> subappClass) {
        if (subappManager == null) return null;
        return subappManager.getSubapp(subappClass);
    }

    public static Path getCloudStoragePath() {
        // Try to get from settings if DefaultSubapp is initialized
        DefaultSubapp ds = getSubappByType(DefaultSubapp.class);
        if (ds != null) {
            DefaultSubappSettings settings = ds.getSubappSettings();
            if (settings != null) {
                String path = settings.getCloudStoragePath();
                if (path != null && !path.isEmpty()) {
                    return Path.of(path);
                }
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
*/
}
