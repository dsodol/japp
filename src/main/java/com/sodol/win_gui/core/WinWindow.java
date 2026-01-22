package com.sodol.win_gui.core;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sodol.win_gui.ffm.WNDCLASSEXW;
import com.sodol.win_gui.ffm.WNDPROC;
import com.sodol.win_gui.ffm.Windows_h;

/**
 * Top-level Win32 window.
 */
public class WinWindow {

    protected static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Static window class registration
    protected static final String WINDOW_CLASS_NAME = "WinGuiWindow";
    protected static boolean windowClassRegistered = false;
    protected static MemorySegment wndProcStub;
    protected static Map<Long, WinWindow> hwndMap = new HashMap<>();
    protected static AtomicInteger windowCounter = new AtomicInteger(0);

    // Instance fields
    protected WinApp app;
    protected MemorySegment hwnd;
    protected String title;
    protected int x, y, width, height;
    protected List<WinControl> children = new ArrayList<>();
    protected int nextControlId = 100;

    public WinWindow(WinApp app, String title, int x, int y, int width, int height) {
        this.app = app;
        this.title = title;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    /**
     * Create and show the window.
     */
    public void create() {
        ensureWindowClassRegistered();

        Arena arena = app.arena();

        // Create class name as wide string
        MemorySegment className = arena.allocateFrom(WINDOW_CLASS_NAME, java.nio.charset.StandardCharsets.UTF_16LE);
        // Add null terminator for UTF-16
        MemorySegment classNameZ = arena.allocate(className.byteSize() + 2);
        classNameZ.copyFrom(className);

        // Create window title as wide string
        MemorySegment windowTitle = arena.allocateFrom(title, java.nio.charset.StandardCharsets.UTF_16LE);
        MemorySegment windowTitleZ = arena.allocate(windowTitle.byteSize() + 2);
        windowTitleZ.copyFrom(windowTitle);

        int style = Windows_h.WS_OVERLAPPEDWINDOW();

        hwnd = Windows_h.CreateWindowExW(
            0,                          // dwExStyle
            classNameZ,                 // lpClassName
            windowTitleZ,               // lpWindowName
            style,                      // dwStyle
            x, y, width, height,        // position and size
            MemorySegment.NULL,         // hWndParent
            MemorySegment.NULL,         // hMenu
            app.hInstance(),            // hInstance
            MemorySegment.NULL          // lpParam
        );

        if (hwnd.address() == 0) {
            log.error("CreateWindowExW failed");
            return;
        }

        long hwndValue = hwnd.address();
        hwndMap.put(hwndValue, this);
        app.registerWindow(this);

        log.debug("Window created: hwnd={}, title={}", hwndValue, title);
    }

    /**
     * Show the window.
     */
    public void show() {
        Windows_h.ShowWindow(hwnd, Windows_h.SW_SHOWNORMAL());
    }

    /**
     * Close the window.
     */
    public void close() {
        Windows_h.DestroyWindow(hwnd);
    }

    /**
     * Add a control to this window.
     */
    public void addControl(WinControl control) {
        control.controlId = nextControlId++;
        control.parent = this;
        children.add(control);
        control.create();
    }

    /**
     * Allocate a unique control ID.
     */
    public int allocateControlId() {
        return nextControlId++;
    }

    // ============ Window procedure ============

    /**
     * Static window procedure - dispatches to instance.
     */
    protected static long staticWindowProc(MemorySegment hwnd, int msg, long wParam, long lParam) {
        long hwndValue = hwnd.address();
        WinWindow window = hwndMap.get(hwndValue);

        if (window != null) {
            return window.windowProc(msg, wParam, lParam);
        }

        return Windows_h.DefWindowProcW(hwnd, msg, wParam, lParam);
    }

    /**
     * Instance window procedure.
     */
    protected long windowProc(int msg, long wParam, long lParam) {
        if (msg == Windows_h.WM_CREATE()) {
            onCreate();
            return 0;
        } else if (msg == Windows_h.WM_CLOSE()) {
            onClose();
            return 0;
        } else if (msg == Windows_h.WM_DESTROY()) {
            onDestroy();
            return 0;
        } else if (msg == Windows_h.WM_COMMAND()) {
            dispatchCommand(wParam, lParam);
            return 0;
        }

        return Windows_h.DefWindowProcW(hwnd, msg, wParam, lParam);
    }

    /**
     * Dispatch WM_COMMAND to child controls.
     */
    protected void dispatchCommand(long wParam, long lParam) {
        int controlId = (int) (wParam & 0xFFFF);
        int notificationCode = (int) ((wParam >> 16) & 0xFFFF);

        for (WinControl child : children) {
            if (child.controlId == controlId) {
                child.handleCommand(notificationCode);
                return;
            }
        }
    }

    // ============ Event methods (override in subclass) ============

    protected void onCreate() {
        log.debug("onCreate");
    }

    protected void onClose() {
        log.debug("onClose");
        close();
    }

    protected void onDestroy() {
        log.debug("onDestroy");
        long hwndValue = hwnd.address();
        hwndMap.remove(hwndValue);
        app.unregisterWindow(this);
    }

    // ============ Window class registration ============

    protected void ensureWindowClassRegistered() {
        if (windowClassRegistered) {
            return;
        }

        Arena arena = app.arena();

        // Create wndproc upcall stub
        wndProcStub = WNDPROC.allocate(WinWindow::staticWindowProc, arena);

        // Allocate WNDCLASSEXW struct
        MemorySegment wc = arena.allocate(WNDCLASSEXW.layout());

        // Create class name
        MemorySegment className = arena.allocateFrom(WINDOW_CLASS_NAME, java.nio.charset.StandardCharsets.UTF_16LE);
        MemorySegment classNameZ = arena.allocate(className.byteSize() + 2);
        classNameZ.copyFrom(className);

        // Fill the struct
        WNDCLASSEXW.cbSize(wc, (int) WNDCLASSEXW.layout().byteSize());
        WNDCLASSEXW.style(wc, Windows_h.CS_HREDRAW() | Windows_h.CS_VREDRAW());
        WNDCLASSEXW.lpfnWndProc(wc, wndProcStub);
        WNDCLASSEXW.cbClsExtra(wc, 0);
        WNDCLASSEXW.cbWndExtra(wc, 0);
        WNDCLASSEXW.hInstance(wc, app.hInstance());
        WNDCLASSEXW.hIcon(wc, MemorySegment.NULL);
        WNDCLASSEXW.hCursor(wc, Windows_h.LoadCursorW(MemorySegment.NULL, Windows_h.IDC_ARROW()));
        WNDCLASSEXW.hbrBackground(wc, MemorySegment.ofAddress(Windows_h.COLOR_WINDOW() + 1));
        WNDCLASSEXW.lpszMenuName(wc, MemorySegment.NULL);
        WNDCLASSEXW.lpszClassName(wc, classNameZ);
        WNDCLASSEXW.hIconSm(wc, MemorySegment.NULL);

        short atom = Windows_h.RegisterClassExW(wc);
        if (atom == 0) {
            log.error("RegisterClassExW failed");
            return;
        }

        windowClassRegistered = true;
        log.debug("Window class registered: {}", WINDOW_CLASS_NAME);
    }

    // ============ Accessors ============

    public MemorySegment hwnd() {
        return hwnd;
    }

    public WinApp app() {
        return app;
    }
}
