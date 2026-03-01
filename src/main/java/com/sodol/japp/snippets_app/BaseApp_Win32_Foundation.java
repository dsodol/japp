package com.sodol.japp.snippets_app;

import com.sodol.infra.AppLogger;
import com.sodol.infra.buildnumber.BuildNumber;
import com.sodol.infra.windows.GDI32;
import com.sodol.infra.windows.Shell32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.core.BaseApp_GUI_Foundation;
import com.sodol.japp.core.BaseApp_Generic_Foundation;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_No_UI_Gen;
import com.sodol.japp.core.cfg.DS_ORM;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Base class for pure Win32 apps (no SWT).
 * Mirrors {@link BaseApp_GUI_Foundation} but uses Win32 via FFM instead of SWT.
 * <p>
 * Provides:
 * - Window creation with WS_OVERLAPPEDWINDOW
 * - DPI awareness
 * - Window position/size persistence
 * - Tray icon support (minimize to tray, minimize on close, start minimized)
 * - Message pump with dispatch to overridable methods
 * - Startup error dialog
 * <p>
 * Subclasses override:
 * - {@link #getWindowClassName()} — unique window class name
 * - {@link #getWindowExStyle()} — extended window style (e.g., add WS_EX_NOACTIVATE)
 * - {@link #getWindowStyle()} — window style
 * - {@link #getWindowClassStyle()} — class style (e.g., CS_DBLCLKS)
 * - {@link #onWindowCreated()} — create child controls
 * - {@link #onSize(int, int)} — reposition child controls
 * - {@link #onCommand(int, int, long)} — handle button clicks, edit notifications
 * - {@link #onNotify(int, long)} — handle ListView notifications
 * - {@link #onMessage(long, int, long, long)} — handle any other messages
 */
public class BaseApp_Win32_Foundation extends BaseApp_Generic_Foundation implements DS_Cfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Window handle
    protected long hwnd;

    // DPI
    protected double dpiScaleX = 1.0;
    protected double dpiScaleY = 1.0;

    // Default GUI font
    protected long hDefaultFont;

    // Menu IDs (high range to avoid collision with child control IDs)
    protected static final int MENU_GENERAL_OPTIONS = 10001;
    protected static final int MENU_EXIT = 10002;

    // Tray icon state
    private MemorySegment trayIconData;  // NOTIFYICONDATAW struct, null if no tray icon
    private Arena trayArena;
    private long hIcon;
    private boolean windowVisible = true;

    // ── Persisted settings ──────────────────────────────────────

    @DS_ORM
    @DS_No_UI_Gen
    protected int windowX = 100;
    @DS_ORM
    @DS_No_UI_Gen
    protected int windowY = 100;
    @DS_ORM
    @DS_No_UI_Gen
    protected int windowWidth = 450;
    @DS_ORM
    @DS_No_UI_Gen
    protected int windowHeight = 500;
    @DS_ORM
    @DS_No_UI_Gen
    protected boolean windowMaximized;

    @DS_ORM
    protected boolean minimizeToTray;
    @DS_ORM
    protected boolean minimizeOnClose;
    @DS_ORM
    protected boolean startMinimized;
    @DS_ORM
    protected boolean alwaysShowTrayIcon = true;

    @DS_ORM
    @DS_No_UI_Gen
    protected String fontFaceName = "";
    @DS_ORM
    @DS_No_UI_Gen
    protected int fontLfHeight;
    @DS_ORM
    @DS_No_UI_Gen
    protected int fontWeight;
    @DS_ORM
    @DS_No_UI_Gen
    protected boolean fontItalic;

    // Runtime-only: tracks whether hDefaultFont is a custom font that needs deletion
    private boolean customFontActive;
    private Arena fontArena;

    // ── Static instance for wndProc dispatch ────────────────────

    private static BaseApp_Win32_Foundation currentInstance;

    // ── Lifecycle ───────────────────────────────────────────────

    public void run(String[] args) {
        try {
            User32.SetProcessDpiAwarenessContext(User32.DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);

            initArgsAndLogging(args);
            this.loadCfg();
            enforceSingleInstance();

            initWindow();

            if (startMinimized) {
                User32.ShowWindow(hwnd, User32.SW_HIDE);
                windowVisible = false;
                showTrayIcon();
                log.info("Started minimized to tray");
            } else {
                User32.ShowWindow(hwnd, windowMaximized ? User32.SW_MAXIMIZE : User32.SW_SHOW);
                if (alwaysShowTrayIcon) {
                    showTrayIcon();
                }
            }

            onWindowCreated();

            // Message loop
            Arena loopArena = Arena.ofConfined();
            MemorySegment msg = loopArena.allocate(User32.MSG_SIZE);
            log.info("Entering message loop");
            User32.RunMessageLoop(msg);
            loopArena.close();

            log.info("App exiting");

        } catch (Throwable t) {
            try {
                log.error("App failed: {}", t.getMessage(), t);
            } catch (Throwable ignored) {
            }

            if (System.console() != null) {
                System.err.println("ERROR: " + t.getMessage());
                t.printStackTrace();
            } else {
                User32.MessageBox(
                        getAppName() + " - Startup Error",
                        t.getMessage(),
                        User32.MB_OK | User32.MB_ICONERROR
                );
            }
            System.exit(1);
        }
    }

    private void initWindow() {
        currentInstance = this;

        // Get default font (may be replaced by custom font below)
        hDefaultFont = User32.GetDefaultGuiFont();

        // Restore custom font if one was persisted
        if (fontFaceName != null && !fontFaceName.isEmpty()) {
            restoreCustomFont();
        }

        // Init common controls (needed for ListView)
        User32.InitCommonControls(User32.ICC_LISTVIEW_CLASSES);

        // Register window class
        Arena globalArena = Arena.global();
        try {
            MethodHandle wndProcMethod = MethodHandles.lookup().findStatic(
                    BaseApp_Win32_Foundation.class,
                    "staticWndProc",
                    MethodType.methodType(long.class, long.class, int.class, long.class, long.class)
            );

            MemorySegment wndProcStub = User32.getLinker().upcallStub(
                    wndProcMethod,
                    User32.WNDPROC_DESCRIPTOR,
                    globalArena
            );

            short atom = User32.RegisterClassEx(globalArena, getWindowClassName(),
                    getWindowClassStyle(), wndProcStub);
            if (atom == 0) {
                throw new RuntimeException("Failed to register window class: " + getWindowClassName());
            }
            log.info("Window class registered: {} (atom={})", getWindowClassName(), atom);

        } catch (NoSuchMethodException | IllegalAccessException e) {
            throw new RuntimeException("Failed to create wndProc upcall", e);
        }

        // Load icon
        hIcon = User32.LoadDefaultIcon();

        // Create window
        String title = getAppName() + " [" + BuildNumber.VALUE + "]";
        hwnd = User32.CreateWindowEx(getWindowExStyle(), getWindowClassName(),
                getWindowStyle(), windowX, windowY, windowWidth, windowHeight, 0);
        if (hwnd == 0) {
            throw new RuntimeException("Failed to create window");
        }

        User32.SetWindowText(hwnd, title);

        // DPI
        try {
            int dpi = User32.GetDpiForWindow(hwnd);
            dpiScaleX = dpi / 96.0;
            dpiScaleY = dpi / 96.0;
            log.info("DPI: {} (scale: {})", dpi, dpiScaleX);
        } catch (Exception e) {
            log.warn("Failed to get DPI: {}", e.getMessage());
        }

        // Restore window placement if we have saved bounds
        if (windowMaximized) {
            User32.SetWindowPlacement(hwnd, User32.SW_MAXIMIZE,
                    windowX, windowY, windowX + windowWidth, windowY + windowHeight);
        }

        log.info("Window created: hwnd=0x{}, bounds=({},{} {}x{}), maximized={}",
                Long.toHexString(hwnd), windowX, windowY, windowWidth, windowHeight, windowMaximized);
    }

    // ── Window procedure ────────────────────────────────────────

    @SuppressWarnings("unused")  // Called via upcall
    private static long staticWndProc(long hWnd, int msg, long wParam, long lParam) {
        if (currentInstance != null) {
            return currentInstance.wndProc(hWnd, msg, wParam, lParam);
        }
        return User32.DefWindowProc(hWnd, msg, wParam, lParam);
    }

    protected long wndProc(long hWnd, int msg, long wParam, long lParam) {
        try {
            switch (msg) {
                case User32.WM_SIZE: {
                    int width = (int) (lParam & 0xFFFF);
                    int height = (int) ((lParam >> 16) & 0xFFFF);
                    int sizeType = (int) wParam;

                    if (sizeType == User32.SIZE_MINIMIZED && minimizeToTray) {
                        hideToTray();
                        return 0;
                    }

                    onSize(width, height);
                    return 0;
                }

                case User32.WM_COMMAND: {
                    int id = (int) (wParam & 0xFFFF);
                    int notifyCode = (int) ((wParam >> 16) & 0xFFFF);
                    onCommand(id, notifyCode, lParam);
                    return 0;
                }

                case User32.WM_CONTEXTMENU: {
                    int screenX = (short) (lParam & 0xFFFF);
                    int screenY = (short) ((lParam >> 16) & 0xFFFF);
                    showContextMenu(screenX, screenY);
                    return 0;
                }

                case User32.WM_NOTIFY: {
                    int id = (int) wParam;
                    onNotify(id, lParam);
                    return 0;
                }

                case User32.WM_CLOSE: {
                    if (minimizeOnClose) {
                        hideToTray();
                        return 0;
                    }
                    onClose();
                    return 0;
                }

                case User32.WM_DESTROY: {
                    onDestroy();
                    return 0;
                }

                case User32.WM_TRAYICON: {
                    int trayMsg = (int) (lParam & 0xFFFF);
                    handleTrayMessage(trayMsg);
                    return 0;
                }

                default:
                    return onMessage(hWnd, msg, wParam, lParam);
            }
        } catch (Throwable t) {
            log.error("Error in wndProc (msg=0x{}): {}", Integer.toHexString(msg), t.getMessage(), t);
            return User32.DefWindowProc(hWnd, msg, wParam, lParam);
        }
    }

    // ── Overridable methods for subclasses ───────────────────────

    protected String getWindowClassName() {
        return "DS_" + getClass().getSimpleName();
    }

    protected int getWindowClassStyle() {
        return 0;
    }

    protected int getWindowExStyle() {
        return 0;
    }

    protected int getWindowStyle() {
        return User32.WS_OVERLAPPEDWINDOW;
    }

    /**
     * Called after window is created and shown. Create child controls here.
     */
    protected void onWindowCreated() {
    }

    /**
     * Called on WM_SIZE. Reposition child controls.
     */
    protected void onSize(int width, int height) {
    }

    /**
     * Called on WM_COMMAND. Handle button clicks and edit notifications.
     */
    protected void onCommand(int id, int notifyCode, long controlHwnd) {
    }

    /**
     * Called on WM_NOTIFY. Handle ListView notifications etc.
     */
    protected void onNotify(int id, long nmhdrPtr) {
    }

    /**
     * Called on WM_CLOSE. Default behavior: save state and destroy.
     */
    protected void onClose() {
        saveWindowState();
        User32.DestroyWindow(hwnd);
    }

    /**
     * Called on WM_DESTROY. Default: remove tray icon, clean up font, shutdown logging, post quit.
     */
    protected void onDestroy() {
        removeTrayIcon();
        destroyCustomFont();
        saveCfg();
        AppLogger.shutdown();
        User32.PostQuitMessage(0);
    }

    /**
     * Catch-all for unhandled messages. Default: DefWindowProc.
     */
    protected long onMessage(long hWnd, int msg, long wParam, long lParam) {
        return User32.DefWindowProc(hWnd, msg, wParam, lParam);
    }

    // ── Window state persistence ────────────────────────────────

    protected void saveWindowState() {
        int[] placement = User32.GetWindowPlacement(hwnd);
        if (placement != null) {
            windowMaximized = (placement[0] == User32.SW_MAXIMIZE);
            // Normal position (even when maximized, this is the restored position)
            windowX = placement[1];
            windowY = placement[2];
            windowWidth = placement[3] - placement[1];
            windowHeight = placement[4] - placement[2];
            log.info("Saved window state: ({},{} {}x{}) maximized={}",
                    windowX, windowY, windowWidth, windowHeight, windowMaximized);
        }
    }

    // ── Context menu ─────────────────────────────────────────────

    private void showContextMenu(int screenX, int screenY) {
        long hMenu = User32.CreatePopupMenu();
        User32.AppendMenu(hMenu, MENU_GENERAL_OPTIONS, "General Options...");
        User32.AppendMenuSeparator(hMenu);
        User32.AppendMenu(hMenu, MENU_EXIT, "Exit");
        int cmd = User32.TrackPopupMenuAt(hMenu, hwnd, screenX, screenY);
        User32.DestroyMenu(hMenu);

        switch (cmd) {
            case MENU_GENERAL_OPTIONS -> openGeneralOptions();
            case MENU_EXIT -> onClose();
        }
    }

    /**
     * Called when General Options is selected. Override to show options dialog.
     */
    protected void openGeneralOptions() {
    }

    // ── Tray icon ───────────────────────────────────────────────

    protected void showTrayIcon() {
        if (trayIconData != null) return; // Already showing

        trayArena = Arena.ofConfined();
        trayIconData = Shell32.TrayIcon_Add(hwnd, 1, User32.WM_TRAYICON,
                hIcon, getAppName(), trayArena);

        if (trayIconData == null) {
            log.warn("Failed to add tray icon");
            trayArena.close();
            trayArena = null;
        } else {
            log.debug("Tray icon added");
        }
    }

    protected void removeTrayIcon() {
        if (trayIconData != null) {
            Shell32.TrayIcon_Delete(trayIconData);
            trayIconData = null;
            if (trayArena != null) {
                trayArena.close();
                trayArena = null;
            }
            log.debug("Tray icon removed");
        }
    }

    protected void hideToTray() {
        User32.ShowWindow(hwnd, User32.SW_HIDE);
        windowVisible = false;
        showTrayIcon();
        log.debug("Window hidden to tray");
    }

    protected void restoreFromTray() {
        User32.ShowWindow(hwnd, User32.SW_SHOW);
        User32.ShowWindow(hwnd, User32.SW_RESTORE);
        User32.SetForegroundWindow(MemorySegment.ofAddress(hwnd));
        windowVisible = true;
        if (!alwaysShowTrayIcon) {
            removeTrayIcon();
        }
        log.debug("Window restored from tray");
    }

    private void handleTrayMessage(int msg) {
        switch (msg) {
            case User32.WM_LBUTTONDOWN:
                restoreFromTray();
                break;

            case 0x0205: // WM_RBUTTONUP
                // Show context menu
                // Need to SetForegroundWindow before TrackPopupMenu (Windows requirement)
                User32.SetForegroundWindow(MemorySegment.ofAddress(hwnd));
                long hMenu = User32.CreatePopupMenu();
                User32.AppendMenu(hMenu, 1, "Show");
                User32.AppendMenuSeparator(hMenu);
                User32.AppendMenu(hMenu, 2, "Exit");
                int cmd = User32.TrackPopupMenu(hMenu, hwnd);
                User32.DestroyMenu(hMenu);

                if (cmd == 1) {
                    restoreFromTray();
                } else if (cmd == 2) {
                    saveWindowState();
                    User32.DestroyWindow(hwnd);
                }
                // Post WM_NULL to dismiss the menu (Windows quirk)
                User32.PostMessage(hwnd, 0, 0, 0);
                break;
        }
    }

    /**
     * Bring a window to the foreground by handle (for single-instance activation).
     */
    public static void BringToForeground(long hWnd) {
        try {
            User32.SetForegroundWindow(MemorySegment.ofAddress(hWnd));
        } catch (Exception e) {
            log.warn("SetForegroundWindow failed: {}", e.getMessage());
        }
    }

    // ── Custom font management ─────────────────────────────────

    private void restoreCustomFont() {
        fontArena = Arena.ofConfined();
        MemorySegment fontSeg = GDI32.CreateFontW(
                fontLfHeight, fontFaceName, fontWeight, fontItalic, fontArena);
        if (fontSeg != null && fontSeg.address() != 0) {
            hDefaultFont = fontSeg.address();
            customFontActive = true;
            log.info("Restored custom font: {} (lfHeight={}, weight={}, italic={})",
                    fontFaceName, fontLfHeight, fontWeight, fontItalic);
        } else {
            fontArena.close();
            fontArena = null;
            log.warn("Failed to restore custom font: {}", fontFaceName);
        }
    }

    /**
     * Apply a custom font. Creates the font, updates hDefaultFont, persists settings.
     * Subclasses should override onFontChanged() to re-font their controls.
     */
    public void applyCustomFont(String faceName, int lfHeight, int weight, boolean italic) {
        destroyCustomFont();

        fontArena = Arena.ofConfined();
        MemorySegment fontSeg = GDI32.CreateFontW(
                lfHeight, faceName, weight, italic, fontArena);
        if (fontSeg != null && fontSeg.address() != 0) {
            hDefaultFont = fontSeg.address();
            customFontActive = true;

            fontFaceName = faceName;
            fontLfHeight = lfHeight;
            fontWeight = weight;
            fontItalic = italic;

            saveCfg();
            onFontChanged();
            log.info("Applied custom font: {} (lfHeight={}, weight={}, italic={})",
                    faceName, lfHeight, weight, italic);
        } else {
            fontArena.close();
            fontArena = null;
            log.error("Failed to create custom font: {}", faceName);
        }
    }

    private void destroyCustomFont() {
        if (customFontActive && fontArena != null) {
            GDI32.DeleteObject(MemorySegment.ofAddress(hDefaultFont));
            fontArena.close();
            fontArena = null;
            customFontActive = false;
        }
    }

    /**
     * Called after the font changes. Override to re-font controls and re-layout.
     */
    protected void onFontChanged() {
    }

    /**
     * Build a human-readable description of the current font.
     */
    public String getFontDescription() {
        if (fontFaceName != null && !fontFaceName.isEmpty()) {
            int ptSize = User32.GetFontHeight(hDefaultFont);
            StringBuilder sb = new StringBuilder(fontFaceName);
            sb.append(", ").append(ptSize).append("px");
            if (fontWeight >= 700) sb.append(", Bold");
            if (fontItalic) sb.append(", Italic");
            return sb.toString();
        }
        return "System Default";
    }

    // ── Accessors ───────────────────────────────────────────────

    public long getHwnd() {
        return hwnd;
    }

    public double getDpiScaleX() {
        return dpiScaleX;
    }

    public double getDpiScaleY() {
        return dpiScaleY;
    }

    public long getDefaultFont() {
        return hDefaultFont;
    }

    public boolean isMinimizeToTray() {
        return minimizeToTray;
    }

    public void setMinimizeToTray(boolean v) {
        this.minimizeToTray = v;
    }

    public boolean isMinimizeOnClose() {
        return minimizeOnClose;
    }

    public void setMinimizeOnClose(boolean v) {
        this.minimizeOnClose = v;
    }

    public boolean isStartMinimized() {
        return startMinimized;
    }

    public void setStartMinimized(boolean v) {
        this.startMinimized = v;
    }

    public boolean isAlwaysShowTrayIcon() {
        return alwaysShowTrayIcon;
    }

    public void setAlwaysShowTrayIcon(boolean v) {
        this.alwaysShowTrayIcon = v;
    }

    public void setCloudStoragePathDir(String v) {
        this.cloudStoragePathDir = v;
    }

    public void setPerMachineStoragePathDir(String v) {
        this.perMachineStoragePathDir = v;
    }

    public String getFontFaceName() {
        return fontFaceName;
    }

    public int getFontLfHeight() {
        return fontLfHeight;
    }

    public int getFontWeight() {
        return fontWeight;
    }

    public boolean isFontItalic() {
        return fontItalic;
    }
}
