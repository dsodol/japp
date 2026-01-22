package com.sodol.win_gui.core;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.sodol.win_gui.ffm.WNDCLASSEXW;
import com.sodol.win_gui.ffm.WNDPROC;
import com.sodol.win_gui.ffm.Windows_h;

/**
 * Top-level Win32 window.
 * Extends WinContainer to support child controls.
 */
public class WinWindow extends WinContainer {

    // Static window class registration
    protected static final String WINDOW_CLASS_NAME = "WinGuiWindow";
    protected static boolean windowClassRegistered = false;
    protected static MemorySegment wndProcStub;
    protected static MemorySegment backgroundBrush;
    protected static Map<Long, WinWindow> hwndMap = new HashMap<>();
    protected static AtomicInteger windowCounter = new AtomicInteger(0);

    // Instance fields
    protected WinApp app;
    protected String title;

    public WinWindow(WinApp app, String title, int x, int y, int width, int height) {
        super(null, x, y, width, height);  // text is null for windows, position/size passed up
        this.app = app;
        this.title = title;
        this.parent = null;  // Top-level window has no parent

        // Query system defaults ONCE - all children inherit from here
        this.background = getSystemBackground();
        this.foreground = getSystemForeground();
        this.fontData = getSystemFontData();
        this.font = new Font(fontData, getArena());  // Create Font object

        create();
    }

    // ============ WinControl abstract implementations ============

    @Override
    protected String windowClass() {
        return WINDOW_CLASS_NAME;
    }

    @Override
    protected int windowStyle() {
        return Windows_h.WS_OVERLAPPEDWINDOW();
    }

    // ============ Arena/hInstance for hierarchy ============

    @Override
    protected Arena getArena() {
        return app.arena();
    }

    @Override
    protected MemorySegment getHInstance() {
        return app.hInstance();
    }

    // ============ Window creation (overrides WinControl.create) ============

    /**
     * Create and show the window.
     */
    @Override
    public void create() {
        ensureWindowClassRegistered();

        Arena arena = getArena();

        // Create class name as wide string
        MemorySegment className = arena.allocateFrom(WINDOW_CLASS_NAME, StandardCharsets.UTF_16LE);
        MemorySegment classNameZ = arena.allocate(className.byteSize() + 2);
        classNameZ.copyFrom(className);

        // Create window title as wide string
        MemorySegment windowTitle = arena.allocateFrom(title, StandardCharsets.UTF_16LE);
        MemorySegment windowTitleZ = arena.allocate(windowTitle.byteSize() + 2);
        windowTitleZ.copyFrom(windowTitle);

        int style = windowStyle();

        hwnd = Windows_h.CreateWindowExW(
            0,                          // dwExStyle
            classNameZ,                 // lpClassName
            windowTitleZ,               // lpWindowName
            style,                      // dwStyle
            x, y, width, height,        // position and size
            MemorySegment.NULL,         // hWndParent (top-level)
            MemorySegment.NULL,         // hMenu
            getHInstance(),             // hInstance
            MemorySegment.NULL          // lpParam
        );

        if (hwnd.address() == 0) {
            log.error("CreateWindowExW failed for window: {}", title);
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

    // ============ Dispose ============

    @Override
    public void dispose() {
        if (isDisposed()) {
            return;
        }

        // Unregister from hwndMap
        if (hwnd != null && hwnd.address() != 0) {
            hwndMap.remove(hwnd.address());
        }

        // Dispose children, then self
        super.dispose();
    }

    // ============ Window class registration ============

    protected void ensureWindowClassRegistered() {
        if (windowClassRegistered) {
            return;
        }

        Arena arena = getArena();

        // Create wndproc upcall stub
        wndProcStub = WNDPROC.allocate(WinWindow::staticWindowProc, arena);

        // Create background brush using system COLOR_BTNFACE
        // GetSysColor returns COLORREF directly
        int colorRef = Windows_h.GetSysColor(Windows_h.COLOR_BTNFACE());
        backgroundBrush = Windows_h.CreateSolidBrush(colorRef);

        // Allocate WNDCLASSEXW struct
        MemorySegment wc = arena.allocate(WNDCLASSEXW.layout());

        // Create class name
        MemorySegment className = arena.allocateFrom(WINDOW_CLASS_NAME, StandardCharsets.UTF_16LE);
        MemorySegment classNameZ = arena.allocate(className.byteSize() + 2);
        classNameZ.copyFrom(className);

        // Fill the struct
        WNDCLASSEXW.cbSize(wc, (int) WNDCLASSEXW.layout().byteSize());
        WNDCLASSEXW.style(wc, Windows_h.CS_HREDRAW() | Windows_h.CS_VREDRAW());
        WNDCLASSEXW.lpfnWndProc(wc, wndProcStub);
        WNDCLASSEXW.cbClsExtra(wc, 0);
        WNDCLASSEXW.cbWndExtra(wc, 0);
        WNDCLASSEXW.hInstance(wc, getHInstance());
        WNDCLASSEXW.hIcon(wc, MemorySegment.NULL);
        WNDCLASSEXW.hCursor(wc, Windows_h.LoadCursorW(MemorySegment.NULL, Windows_h.IDC_ARROW()));
        WNDCLASSEXW.hbrBackground(wc, backgroundBrush);  // Use our custom brush
        WNDCLASSEXW.lpszMenuName(wc, MemorySegment.NULL);
        WNDCLASSEXW.lpszClassName(wc, classNameZ);
        WNDCLASSEXW.hIconSm(wc, MemorySegment.NULL);

        short atom = Windows_h.RegisterClassExW(wc);
        if (atom == 0) {
            log.error("RegisterClassExW failed");
            return;
        }

        windowClassRegistered = true;
        log.debug("Window class registered: {} with system COLOR_BTNFACE", WINDOW_CLASS_NAME);
    }

    // ============ Accessors ============

    public WinApp app() {
        return app;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
        if (hwnd != null && hwnd.address() != 0) {
            Arena arena = getArena();
            MemorySegment titleSeg = arena.allocateFrom(title, StandardCharsets.UTF_16LE);
            MemorySegment titleZ = arena.allocate(titleSeg.byteSize() + 2);
            titleZ.copyFrom(titleSeg);
            Windows_h.SetWindowTextW(hwnd, titleZ);
        }
    }
}
