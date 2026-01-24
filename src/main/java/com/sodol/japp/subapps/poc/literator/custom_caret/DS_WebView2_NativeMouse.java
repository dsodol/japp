package com.sodol.japp.subapps.poc.literator.custom_caret;

import com.sodol.japp.webview2.DS_WebView2;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * Extended DS_WebView2 with native mouse interception via window subclassing.
 *
 * Mouse clicks are intercepted at the Windows message level before WebView2
 * processes them. This allows Java to handle all mouse input directly.
 */
public class DS_WebView2_NativeMouse extends DS_WebView2 {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Mouse handler
    private MouseHandler mouseHandler;

    // Subclassing state
    private long webView2ChildHwnd;
    private long originalWndProc;
    private MemorySegment customWndProcStub;
    private Arena subclassArena;

    @FunctionalInterface
    public interface MouseHandler {
        void handleClick(int x, int y);
    }

    public DS_WebView2_NativeMouse(Composite parent, int style) {
        super(parent, style);
    }

    public DS_WebView2_NativeMouse(Composite parent, int style, Runnable onReady) {
        super(parent, style, onReady);
    }

    /**
     * Set handler for native mouse events.
     * When set, mouse clicks are intercepted before WebView2 processes them.
     */
    public void setMouseHandler(MouseHandler handler) {
        log.info("setMouseHandler: handler={}", handler != null ? "SET" : "NULL");
        this.mouseHandler = handler;

        if (handler != null && webView2ChildHwnd == 0) {
            // Delay subclassing slightly to ensure WebView2 has created its window
            getDisplay().timerExec(100, this::subclassWebView2Window);
        }
    }

    private void subclassWebView2Window() {
        if (isDisposed()) {
            log.warn("subclassWebView2Window: control disposed");
            return;
        }

        if (webView2ChildHwnd != 0) {
            log.trace("subclassWebView2Window: already subclassed");
            return;
        }

        log.info("subclassWebView2Window: starting, parent handle=0x{}", Long.toHexString(handle));

        // Find the deepest child window (WebView2 creates nested windows)
        long targetHwnd = findDeepestChild(handle);

        if (targetHwnd == 0) {
            log.error("subclassWebView2Window: no child window found");
            return;
        }

        log.info("subclassWebView2Window: found target hwnd=0x{}", Long.toHexString(targetHwnd));
        webView2ChildHwnd = targetHwnd;

        // Create arena for subclass resources
        subclassArena = Arena.ofShared();

        // Create WndProc stub
        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findVirtual(DS_WebView2_NativeMouse.class, "wndProc",
                            MethodType.methodType(long.class, long.class, int.class, long.class, long.class))
                    .bindTo(this);
            customWndProcStub = Linker.nativeLinker().upcallStub(mh,
                    FunctionDescriptor.of(ValueLayout.JAVA_LONG,
                            ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG),
                    subclassArena);
        } catch (ReflectiveOperationException e) {
            log.error("subclassWebView2Window: failed to create WndProc stub", e);
            return;
        }

        // Get original WndProc and install ours
        originalWndProc = getWindowLongPtr(webView2ChildHwnd, -4);  // GWLP_WNDPROC
        log.info("subclassWebView2Window: original WndProc=0x{}", Long.toHexString(originalWndProc));

        long result = setWindowLongPtr(webView2ChildHwnd, -4, customWndProcStub.address());
        log.info("subclassWebView2Window: SetWindowLongPtr returned 0x{}, new WndProc=0x{}",
                Long.toHexString(result), Long.toHexString(customWndProcStub.address()));
    }

    /**
     * Custom WndProc - intercepts mouse messages.
     */
    @SuppressWarnings("unused")
    private long wndProc(long hwnd, int msg, long wParam, long lParam) {
        // WM_LBUTTONDOWN = 0x0201
        if (msg == 0x0201) {
            int x = (int) (lParam & 0xFFFF);
            int y = (int) ((lParam >> 16) & 0xFFFF);

            // Post to UI thread for logging and handler invocation
            getDisplay().asyncExec(() -> {
                log.info("wndProc: WM_LBUTTONDOWN at ({}, {})", x, y);
                if (mouseHandler != null) {
                    try {
                        mouseHandler.handleClick(x, y);
                    } catch (Throwable t) {
                        log.error("wndProc: handler exception", t);
                    }
                }
            });

            return 0;  // Block from WebView2
        }

        // Pass other messages to original WndProc
        return callWindowProc(originalWndProc, hwnd, msg, wParam, lParam);
    }

    /**
     * Find deepest child window by recursive traversal.
     */
    private long findDeepestChild(long parentHwnd) {
        long[] foundHwnd = {0};

        try {
            MethodHandle mh = MethodHandles.lookup()
                    .findStatic(DS_WebView2_NativeMouse.class, "enumChildCallback",
                            MethodType.methodType(int.class, long[].class, long.class, long.class))
                    .bindTo(foundHwnd);

            try (Arena tempArena = Arena.ofConfined()) {
                MemorySegment callback = Linker.nativeLinker().upcallStub(mh,
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG),
                        tempArena);

                enumChildWindows(parentHwnd, callback, 0);
            }
        } catch (ReflectiveOperationException e) {
            log.error("findDeepestChild: exception", e);
            return 0;
        }

        if (foundHwnd[0] == 0) {
            return parentHwnd == handle ? 0 : parentHwnd;
        }

        // Recurse
        long deeper = findDeepestChild(foundHwnd[0]);
        return deeper != 0 ? deeper : foundHwnd[0];
    }

    @SuppressWarnings("unused")
    private static int enumChildCallback(long[] result, long hwnd, long lParam) {
        result[0] = hwnd;
        return 0;  // Stop after first child
    }

    // ========== FFM: user32.dll functions ==========

    private static final SymbolLookup USER32 = SymbolLookup.libraryLookup("user32.dll", Arena.global());

    private static final MethodHandle ENUM_CHILD_WINDOWS;
    private static final MethodHandle GET_WINDOW_LONG_PTR;
    private static final MethodHandle SET_WINDOW_LONG_PTR;
    private static final MethodHandle CALL_WINDOW_PROC;

    static {
        Linker linker = Linker.nativeLinker();

        ENUM_CHILD_WINDOWS = linker.downcallHandle(
                USER32.findOrThrow("EnumChildWindows"),
                FunctionDescriptor.of(ValueLayout.JAVA_INT,
                        ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));

        GET_WINDOW_LONG_PTR = linker.downcallHandle(
                USER32.findOrThrow("GetWindowLongPtrW"),
                FunctionDescriptor.of(ValueLayout.JAVA_LONG,
                        ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));

        SET_WINDOW_LONG_PTR = linker.downcallHandle(
                USER32.findOrThrow("SetWindowLongPtrW"),
                FunctionDescriptor.of(ValueLayout.JAVA_LONG,
                        ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));

        CALL_WINDOW_PROC = linker.downcallHandle(
                USER32.findOrThrow("CallWindowProcW"),
                FunctionDescriptor.of(ValueLayout.JAVA_LONG,
                        ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT,
                        ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));
    }

    private static int enumChildWindows(long hWndParent, MemorySegment callback, long lParam) {
        try {
            return (int) ENUM_CHILD_WINDOWS.invokeExact(hWndParent, callback, lParam);
        } catch (Throwable t) {
            log.error("enumChildWindows: exception", t);
            return 0;
        }
    }

    private static long getWindowLongPtr(long hWnd, int nIndex) {
        try {
            return (long) GET_WINDOW_LONG_PTR.invokeExact(hWnd, nIndex);
        } catch (Throwable t) {
            log.error("getWindowLongPtr: exception", t);
            return 0;
        }
    }

    private static long setWindowLongPtr(long hWnd, int nIndex, long dwNewLong) {
        try {
            return (long) SET_WINDOW_LONG_PTR.invokeExact(hWnd, nIndex, dwNewLong);
        } catch (Throwable t) {
            log.error("setWindowLongPtr: exception", t);
            return 0;
        }
    }

    private static long callWindowProc(long prevWndProc, long hWnd, int msg, long wParam, long lParam) {
        try {
            return (long) CALL_WINDOW_PROC.invokeExact(prevWndProc, hWnd, msg, wParam, lParam);
        } catch (Throwable t) {
            log.error("callWindowProc: exception", t);
            return 0;
        }
    }
}
