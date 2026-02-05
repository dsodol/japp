package com.sodol.infra.windows;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

/**
 * FFM bindings to Windows user32.dll for window management.
 * Requires Java 22+ (FFM API is stable).
 *
 * Used for single-instance window activation.
 */
public final class User32 {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup USER32;

    // ShowWindow commands
    public static final int SW_RESTORE = 9;
    public static final int SW_SHOW = 5;

    // MessageBox flags
    public static final int MB_OK = 0x00000000;
    public static final int MB_ICONERROR = 0x00000010;

    // DPI Awareness Context values (pointer-sized handles, but predefined as constants)
    public static final long DPI_AWARENESS_CONTEXT_UNAWARE = -1L;
    public static final long DPI_AWARENESS_CONTEXT_SYSTEM_AWARE = -2L;
    public static final long DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE = -3L;
    public static final long DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2 = -4L;
    public static final long DPI_AWARENESS_CONTEXT_UNAWARE_GDISCALED = -5L;

    // Window style index for GetWindowLong/SetWindowLong
    public static final int GWL_EXSTYLE = -20;

    // Extended window styles
    public static final int WS_EX_LAYERED = 0x00080000;
    public static final int WS_EX_TRANSPARENT = 0x00000020;
    public static final int WS_EX_TOOLWINDOW = 0x00000080;
    public static final int WS_EX_TOPMOST = 0x00000008;
    public static final int WS_EX_NOACTIVATE = 0x08000000;

    // UpdateLayeredWindow flags
    public static final int ULW_ALPHA = 0x00000002;

    // SetWindowPos flags
    public static final int SWP_NOSIZE = 0x0001;
    public static final int SWP_NOMOVE = 0x0002;
    public static final int SWP_NOZORDER = 0x0004;
    public static final int SWP_NOACTIVATE = 0x0010;
    public static final int SWP_SHOWWINDOW = 0x0040;

    // SetWindowPos hWndInsertAfter special values
    public static final long HWND_TOPMOST = -1L;
    public static final long HWND_TOP = 0L;

    // Keyboard hook constants
    public static final int WH_KEYBOARD_LL = 13;
    public static final int VK_CAPITAL = 0x14;  // Caps Lock
    public static final int VK_SHIFT = 0x10;
    public static final int VK_CONTROL = 0x11;
    public static final int VK_MENU = 0x12;     // Alt
    public static final int WM_KEYDOWN = 0x0100;
    public static final int WM_KEYUP = 0x0101;
    public static final int WM_SYSKEYDOWN = 0x0104;
    public static final int WM_SYSKEYUP = 0x0105;

    // BLENDFUNCTION packed as int: BlendOp=0, BlendFlags=0, SourceConstantAlpha=255, AlphaFormat=1
    // Layout: [BlendOp, BlendFlags, SourceConstantAlpha, AlphaFormat] in little-endian
    public static final int BLENDFUNCTION_PER_PIXEL_ALPHA = (1 << 24) | (255 << 16);  // AC_SRC_ALPHA=1, alpha=255

    // Method handles
    private static final MethodHandle findWindowW;
    private static final MethodHandle setForegroundWindow;
    private static final MethodHandle showWindow;
    private static final MethodHandle isIconic;
    private static final MethodHandle isWindowVisible;
    private static final MethodHandle enumWindows;
    private static final MethodHandle getWindowTextW;
    private static final MethodHandle getWindowTextLengthW;
    private static final MethodHandle messageBoxW;
    private static final MethodHandle getPhysicalCursorPos;
    private static final MethodHandle setProcessDpiAwarenessContext;
    private static final MethodHandle getDpiForWindow;
    private static final MethodHandle updateLayeredWindow;
    private static final MethodHandle getWindowLongW;
    private static final MethodHandle setWindowLongW;
    private static final MethodHandle setWindowPos;
    private static final MethodHandle getClientRect;
    private static final MethodHandle screenToClient;
    private static final MethodHandle setWindowsHookExW;
    private static final MethodHandle unhookWindowsHookEx;
    private static final MethodHandle callNextHookEx;
    private static final MethodHandle getKeyState;
    private static final MethodHandle getModuleHandleW;

    // EnumWindows callback descriptor: BOOL CALLBACK EnumWindowsProc(HWND, LPARAM)
    private static final FunctionDescriptor ENUM_WINDOWS_CALLBACK = FunctionDescriptor.of(
            ValueLayout.JAVA_INT,   // BOOL return
            ValueLayout.ADDRESS,    // HWND
            ValueLayout.JAVA_LONG   // LPARAM
    );

    // LowLevelKeyboardProc callback descriptor: LRESULT CALLBACK LowLevelKeyboardProc(int nCode, WPARAM wParam, LPARAM lParam)
    public static final FunctionDescriptor LOW_LEVEL_KEYBOARD_PROC = FunctionDescriptor.of(
            ValueLayout.JAVA_LONG,   // LRESULT return
            ValueLayout.JAVA_INT,    // nCode
            ValueLayout.JAVA_LONG,   // wParam (message type: WM_KEYDOWN, etc.)
            ValueLayout.JAVA_LONG    // lParam (pointer to KBDLLHOOKSTRUCT)
    );

    static {
        USER32 = SymbolLookup.libraryLookup("user32", Arena.global());

        // HWND FindWindowW(LPCWSTR lpClassName, LPCWSTR lpWindowName)
        findWindowW = LINKER.downcallHandle(
                USER32.find("FindWindowW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HWND return
                        ValueLayout.ADDRESS,    // lpClassName
                        ValueLayout.ADDRESS     // lpWindowName
                )
        );

        // BOOL SetForegroundWindow(HWND hWnd)
        setForegroundWindow = LINKER.downcallHandle(
                USER32.find("SetForegroundWindow").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // hWnd
                )
        );

        // BOOL ShowWindow(HWND hWnd, int nCmdShow)
        showWindow = LINKER.downcallHandle(
                USER32.find("ShowWindow").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hWnd
                        ValueLayout.JAVA_INT    // nCmdShow
                )
        );

        // BOOL IsIconic(HWND hWnd)
        isIconic = LINKER.downcallHandle(
                USER32.find("IsIconic").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // hWnd
                )
        );

        // BOOL IsWindowVisible(HWND hWnd)
        isWindowVisible = LINKER.downcallHandle(
                USER32.find("IsWindowVisible").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // hWnd
                )
        );

        // BOOL EnumWindows(WNDENUMPROC lpEnumFunc, LPARAM lParam)
        enumWindows = LINKER.downcallHandle(
                USER32.find("EnumWindows").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // lpEnumFunc (callback)
                        ValueLayout.JAVA_LONG   // lParam
                )
        );

        // int GetWindowTextW(HWND hWnd, LPWSTR lpString, int nMaxCount)
        getWindowTextW = LINKER.downcallHandle(
                USER32.find("GetWindowTextW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // int return (length)
                        ValueLayout.ADDRESS,    // hWnd
                        ValueLayout.ADDRESS,    // lpString
                        ValueLayout.JAVA_INT    // nMaxCount
                )
        );

        // int GetWindowTextLengthW(HWND hWnd)
        getWindowTextLengthW = LINKER.downcallHandle(
                USER32.find("GetWindowTextLengthW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // int return
                        ValueLayout.ADDRESS     // hWnd
                )
        );

        // int MessageBoxW(HWND hWnd, LPCWSTR lpText, LPCWSTR lpCaption, UINT uType)
        messageBoxW = LINKER.downcallHandle(
                USER32.find("MessageBoxW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // int return (button pressed)
                        ValueLayout.ADDRESS,    // hWnd (NULL for no owner)
                        ValueLayout.ADDRESS,    // lpText
                        ValueLayout.ADDRESS,    // lpCaption
                        ValueLayout.JAVA_INT    // uType (flags)
                )
        );

        // BOOL GetPhysicalCursorPos(LPPOINT lpPoint)
        // POINT is struct { LONG x, LONG y } - two 32-bit ints
        getPhysicalCursorPos = LINKER.downcallHandle(
                USER32.find("GetPhysicalCursorPos").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // LPPOINT
                )
        );

        // BOOL SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT value)
        // DPI_AWARENESS_CONTEXT is a HANDLE but predefined values are small negative integers
        setProcessDpiAwarenessContext = LINKER.downcallHandle(
                USER32.find("SetProcessDpiAwarenessContext").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG   // DPI_AWARENESS_CONTEXT as long
                )
        );

        // UINT GetDpiForWindow(HWND hwnd)
        getDpiForWindow = LINKER.downcallHandle(
                USER32.find("GetDpiForWindow").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // UINT return (DPI value)
                        ValueLayout.JAVA_LONG   // HWND
                )
        );

        // BOOL UpdateLayeredWindow(HWND hwnd, HDC hdcDst, POINT *pptDst, SIZE *psize,
        //                          HDC hdcSrc, POINT *pptSrc, COLORREF crKey,
        //                          BLENDFUNCTION *pblend, DWORD dwFlags)
        updateLayeredWindow = LINKER.downcallHandle(
                USER32.find("UpdateLayeredWindow").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hwnd
                        ValueLayout.ADDRESS,    // hdcDst (NULL)
                        ValueLayout.ADDRESS,    // pptDst (NULL or POINT*)
                        ValueLayout.ADDRESS,    // psize (SIZE*)
                        ValueLayout.ADDRESS,    // hdcSrc
                        ValueLayout.ADDRESS,    // pptSrc (POINT*)
                        ValueLayout.JAVA_INT,   // crKey (0)
                        ValueLayout.ADDRESS,    // pblend (BLENDFUNCTION*)
                        ValueLayout.JAVA_INT    // dwFlags (ULW_ALPHA)
                )
        );

        // LONG GetWindowLongW(HWND hWnd, int nIndex)
        getWindowLongW = LINKER.downcallHandle(
                USER32.find("GetWindowLongW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // LONG return
                        ValueLayout.ADDRESS,    // hWnd
                        ValueLayout.JAVA_INT    // nIndex
                )
        );

        // LONG SetWindowLongW(HWND hWnd, int nIndex, LONG dwNewLong)
        setWindowLongW = LINKER.downcallHandle(
                USER32.find("SetWindowLongW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // LONG return (previous value)
                        ValueLayout.ADDRESS,    // hWnd
                        ValueLayout.JAVA_INT,   // nIndex
                        ValueLayout.JAVA_INT    // dwNewLong
                )
        );

        // BOOL SetWindowPos(HWND hWnd, HWND hWndInsertAfter, int X, int Y,
        //                   int cx, int cy, UINT uFlags)
        setWindowPos = LINKER.downcallHandle(
                USER32.find("SetWindowPos").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hWnd
                        ValueLayout.ADDRESS,    // hWndInsertAfter
                        ValueLayout.JAVA_INT,   // X
                        ValueLayout.JAVA_INT,   // Y
                        ValueLayout.JAVA_INT,   // cx (width)
                        ValueLayout.JAVA_INT,   // cy (height)
                        ValueLayout.JAVA_INT    // uFlags
                )
        );

        // BOOL GetClientRect(HWND hWnd, LPRECT lpRect)
        // RECT is struct { LONG left, top, right, bottom } - four 32-bit ints
        getClientRect = LINKER.downcallHandle(
                USER32.find("GetClientRect").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hWnd
                        ValueLayout.ADDRESS     // lpRect
                )
        );

        // BOOL ScreenToClient(HWND hWnd, LPPOINT lpPoint)
        // POINT is struct { LONG x, LONG y } - two 32-bit ints
        screenToClient = LINKER.downcallHandle(
                USER32.find("ScreenToClient").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hWnd
                        ValueLayout.ADDRESS     // lpPoint
                )
        );

        // HHOOK SetWindowsHookExW(int idHook, HOOKPROC lpfn, HINSTANCE hMod, DWORD dwThreadId)
        setWindowsHookExW = LINKER.downcallHandle(
                USER32.find("SetWindowsHookExW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HHOOK return
                        ValueLayout.JAVA_INT,   // idHook
                        ValueLayout.ADDRESS,    // lpfn (callback)
                        ValueLayout.ADDRESS,    // hMod (NULL for current process)
                        ValueLayout.JAVA_INT    // dwThreadId (0 for all threads)
                )
        );

        // BOOL UnhookWindowsHookEx(HHOOK hhk)
        unhookWindowsHookEx = LINKER.downcallHandle(
                USER32.find("UnhookWindowsHookEx").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // hhk
                )
        );

        // LRESULT CallNextHookEx(HHOOK hhk, int nCode, WPARAM wParam, LPARAM lParam)
        callNextHookEx = LINKER.downcallHandle(
                USER32.find("CallNextHookEx").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_LONG,  // LRESULT return
                        ValueLayout.ADDRESS,    // hhk (can be NULL for low-level hooks)
                        ValueLayout.JAVA_INT,   // nCode
                        ValueLayout.JAVA_LONG,  // wParam
                        ValueLayout.JAVA_LONG   // lParam
                )
        );

        // SHORT GetKeyState(int nVirtKey)
        getKeyState = LINKER.downcallHandle(
                USER32.find("GetKeyState").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_SHORT,  // SHORT return
                        ValueLayout.JAVA_INT     // nVirtKey
                )
        );

        // HMODULE GetModuleHandleW(LPCWSTR lpModuleName)
        SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32", Arena.global());
        getModuleHandleW = LINKER.downcallHandle(
                kernel32.find("GetModuleHandleW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HMODULE return
                        ValueLayout.ADDRESS     // lpModuleName (NULL for current exe)
                )
        );

    }

    private User32() {}

    /**
     * Find a window by its title.
     *
     * @param windowTitle The window title to search for (partial match not supported)
     * @return Window handle if found, null segment (address 0) if not found
     */
    public static MemorySegment FindWindow(String windowTitle) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment titleSegment = allocateWideString(arena, windowTitle);

            return (MemorySegment) findWindowW.invokeExact(
                    MemorySegment.NULL,  // No class name filter
                    titleSegment
            );
        } catch (Throwable t) {
            throw new RuntimeException("FindWindowW failed", t);
        }
    }

    /**
     * Find a window by AppUserModelID using EnumWindows + Shell32 COM.
     * Enumerates all windows and checks their AppUserModelID property.
     *
     * @param appUserModelID The AppUserModelID to search for (e.g., "com.sodol.japp.core.BaseApp")
     * @return Window handle if found, NULL segment if not found
     */
    public static MemorySegment FindWindowByAppUserModelID(String appUserModelID) {
        AtomicReference<MemorySegment> result = new AtomicReference<>(MemorySegment.NULL);

        try (Arena arena = Arena.ofConfined()) {
            // Create callback that checks each window's AppUserModelID
            MethodHandle callback = MethodHandles.lookup().findStatic(
                    User32.class,
                    "enumWindowsCallbackAppId",
                    MethodType.methodType(int.class, MemorySegment.class, long.class,
                            String.class, AtomicReference.class)
            );

            // Bind the appUserModelID and result to the callback
            MethodHandle boundCallback = MethodHandles.insertArguments(callback, 2,
                    appUserModelID, result);

            // Create upcall stub
            MemorySegment callbackStub = LINKER.upcallStub(
                    boundCallback,
                    ENUM_WINDOWS_CALLBACK,
                    arena
            );

            // Call EnumWindows
            int ignored = (int) enumWindows.invokeExact(callbackStub, 0L);

        } catch (Throwable t) {
            throw new RuntimeException("FindWindowByAppUserModelID failed", t);
        }

        return result.get();
    }

    /**
     * Callback for EnumWindows - checks if window has matching AppUserModelID.
     * Returns 0 to stop enumeration when found, 1 to continue.
     */
    @SuppressWarnings("unused")  // Called via reflection from upcall
    private static int enumWindowsCallbackAppId(MemorySegment hwnd, long lParam,
            String targetAppId, AtomicReference<MemorySegment> result) {
        try {
            // Note: Do NOT skip invisible windows - we want to find windows minimized to tray
            // The caller will restore/show them after finding

            // Get window's AppUserModelID via Shell32 COM
            String windowAppId = Shell32.GetWindowAppUserModelID(hwnd);

            // Log every window that has an AppUserModelID
            if (windowAppId != null) {
                log.trace("enumWindowsCallbackAppId: hwnd=0x{}, appId={}, target={}, match={}",
                        Long.toHexString(hwnd.address()), windowAppId, targetAppId, windowAppId.equals(targetAppId));
            }

            if (windowAppId != null && windowAppId.equals(targetAppId)) {
                log.trace("enumWindowsCallbackAppId: FOUND match hwnd=0x{}", Long.toHexString(hwnd.address()));
                result.set(hwnd);
                return 0;  // Stop enumeration - found it
            }

            return 1;  // Continue enumeration
        } catch (Throwable t) {
            log.trace("enumWindowsCallbackAppId: exception for hwnd=0x{}: {}", Long.toHexString(hwnd.address()), t.getMessage());
            return 1;  // Continue on error
        }
    }

    /**
     * Find a window by title prefix using EnumWindows.
     * Useful when window title includes build number (e.g., "Freeway [build]").
     *
     * @param titlePrefix The window title prefix (e.g., "Freeway")
     * @return Window handle if found, NULL segment if not found
     */
    public static MemorySegment FindWindowByPrefix(String titlePrefix) {
        AtomicReference<MemorySegment> result = new AtomicReference<>(MemorySegment.NULL);

        try (Arena arena = Arena.ofConfined()) {
            // Create callback that checks each window's title
            MethodHandle callback = MethodHandles.lookup().findStatic(
                    User32.class,
                    "enumWindowsCallback",
                    MethodType.methodType(int.class, MemorySegment.class, long.class,
                            String.class, AtomicReference.class, Arena.class)
            );

            // Bind the prefix and result to the callback
            MethodHandle boundCallback = MethodHandles.insertArguments(callback, 2,
                    titlePrefix, result, arena);

            // Create upcall stub
            MemorySegment callbackStub = LINKER.upcallStub(
                    boundCallback,
                    ENUM_WINDOWS_CALLBACK,
                    arena
            );

            // Call EnumWindows (must capture return for invokeExact)
            int ignored = (int) enumWindows.invokeExact(callbackStub, 0L);

        } catch (Throwable t) {
            throw new RuntimeException("FindWindowByPrefix failed", t);
        }

        return result.get();
    }

    /**
     * Callback for EnumWindows - checks if window title starts with prefix.
     * Returns 0 to stop enumeration when found, 1 to continue.
     */
    @SuppressWarnings("unused")  // Called via reflection from upcall
    private static int enumWindowsCallback(MemorySegment hwnd, long lParam,
            String prefix, AtomicReference<MemorySegment> result, Arena arena) {
        try {
            // Get window title length
            int length = (int) getWindowTextLengthW.invokeExact(hwnd);
            if (length == 0) {
                return 1;  // Continue enumeration
            }

            // Allocate buffer and get title
            MemorySegment buffer = arena.allocate((length + 1) * 2L);  // UTF-16
            int copied = (int) getWindowTextW.invokeExact(hwnd, buffer, length + 1);
            if (copied == 0) {
                return 1;  // Continue
            }

            // Convert to String and check prefix
            String title = new String(buffer.toArray(ValueLayout.JAVA_BYTE), 0,
                    copied * 2, StandardCharsets.UTF_16LE);

            if (title.startsWith(prefix)) {
                result.set(hwnd);
                return 0;  // Stop enumeration - found it
            }

            return 1;  // Continue enumeration
        } catch (Throwable t) {
            return 1;  // Continue on error
        }
    }

    /**
     * Bring a window to the foreground.
     */
    public static boolean SetForegroundWindow(MemorySegment hWnd) {
        try {
            int result = (int) setForegroundWindow.invokeExact(hWnd);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("SetForegroundWindow failed", t);
        }
    }

    /**
     * Show/restore a window.
     *
     * @param hWnd     Window handle
     * @param nCmdShow Command (use SW_RESTORE to restore from minimized)
     */
    public static boolean ShowWindow(MemorySegment hWnd, int nCmdShow) {
        try {
            int result = (int) showWindow.invokeExact(hWnd, nCmdShow);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("ShowWindow failed", t);
        }
    }

    /**
     * Check if a window is minimized.
     */
    public static boolean IsIconic(MemorySegment hWnd) {
        try {
            int result = (int) isIconic.invokeExact(hWnd);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("IsIconic failed", t);
        }
    }

    /**
     * Check if a window is visible.
     * Returns false for hidden windows (e.g., minimized to tray via setVisible(false)).
     */
    public static boolean IsWindowVisible(MemorySegment hWnd) {
        try {
            int result = (int) isWindowVisible.invokeExact(hWnd);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("IsWindowVisible failed", t);
        }
    }

    /**
     * Activate an existing window - show if hidden, restore if minimized, bring to foreground.
     * Uses the TOPMOST trick to bypass Windows foreground lock restrictions.
     *
     * @param hWnd Window handle
     */
    public static void ActivateWindow(MemorySegment hWnd) {
        if (hWnd == null || hWnd.address() == 0) {
            return;
        }

        long hwndAddr = hWnd.address();

        // Show if hidden (e.g., minimized to tray)
        if (!IsWindowVisible(hWnd)) {
            ShowWindow(hWnd, SW_SHOW);
        }

        // Restore if minimized to taskbar
        if (IsIconic(hWnd)) {
            ShowWindow(hWnd, SW_RESTORE);
        }

        // TOPMOST trick: temporarily make window topmost, then remove the flag.
        // This bypasses Windows' foreground lock restrictions.
        SetWindowPos(hwndAddr, HWND_TOPMOST, 0, 0, 0, 0,
                SWP_NOMOVE | SWP_NOSIZE | SWP_SHOWWINDOW);
        SetWindowPos(hwndAddr, HWND_TOP, 0, 0, 0, 0,
                SWP_NOMOVE | SWP_NOSIZE | SWP_SHOWWINDOW);

        // Now SetForegroundWindow should succeed
        SetForegroundWindow(hWnd);
    }

    /**
     * Display a message box.
     *
     * @param title   Dialog title
     * @param message Message text (can be multi-line with \n)
     * @param flags   Combination of MB_* flags (e.g., MB_OK | MB_ICONERROR)
     * @return Button ID pressed (1 for OK)
     */
    public static int MessageBox(String title, String message, int flags) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment titleSeg = allocateWideString(arena, title);
            MemorySegment msgSeg = allocateWideString(arena, message);
            return (int) messageBoxW.invokeExact(
                    MemorySegment.NULL,  // No owner window
                    msgSeg,
                    titleSeg,
                    flags
            );
        } catch (Throwable t) {
            throw new RuntimeException("MessageBoxW failed", t);
        }
    }

    /**
     * Get physical cursor position (not affected by DPI virtualization).
     * @return int[2] with {x, y} or null on failure
     */
    public static int[] GetPhysicalCursorPos() {
        try (Arena arena = Arena.ofConfined()) {
            // POINT struct: two 32-bit LONGs
            MemorySegment point = arena.allocate(8);  // 2 * 4 bytes
            int result = (int) getPhysicalCursorPos.invokeExact(point);
            if (result != 0) {
                int x = point.get(ValueLayout.JAVA_INT, 0);
                int y = point.get(ValueLayout.JAVA_INT, 4);
                return new int[] { x, y };
            }
            return null;
        } catch (Throwable t) {
            throw new RuntimeException("GetPhysicalCursorPos failed", t);
        }
    }

    /**
     * Set the DPI awareness context for the entire process.
     * Must be called before any UI is created (before Display instantiation in SWT).
     *
     * @param context One of DPI_AWARENESS_CONTEXT_* constants
     * @return true if successful, false if already set or failed
     */
    public static boolean SetProcessDpiAwarenessContext(long context) {
        try {
            int result = (int) setProcessDpiAwarenessContext.invokeExact(context);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("SetProcessDpiAwarenessContext failed", t);
        }
    }

    /**
     * Get the DPI for a window. Returns the actual DPI of the monitor
     * the window is on (e.g., 144 at 150% scaling, 96 at 100%).
     *
     * @param hwnd Window handle
     * @return DPI value (96 = 100%, 120 = 125%, 144 = 150%, 192 = 200%)
     */
    public static int GetDpiForWindow(long hwnd) {
        try {
            return (int) getDpiForWindow.invokeExact(hwnd);
        } catch (Throwable t) {
            throw new RuntimeException("GetDpiForWindow failed", t);
        }
    }

    /**
     * Update a layered window's content and/or position.
     * Used for per-pixel alpha transparency with 32-bit ARGB bitmaps.
     *
     * @param hwnd     Window handle (must have WS_EX_LAYERED style)
     * @param hdcSrc   Source device context containing the bitmap
     * @param width    Width of the layered window content
     * @param height   Height of the layered window content
     * @param srcX     X offset in source DC (usually 0)
     * @param srcY     Y offset in source DC (usually 0)
     * @return true if successful
     */
    public static boolean UpdateLayeredWindow(long hwnd, MemorySegment hdcSrc,
            int width, int height, int srcX, int srcY) {
        try (Arena arena = Arena.ofConfined()) {
            // SIZE structure (width, height)
            MemorySegment size = arena.allocate(8);
            size.set(ValueLayout.JAVA_INT, 0, width);
            size.set(ValueLayout.JAVA_INT, 4, height);

            // Source POINT (srcX, srcY)
            MemorySegment srcPoint = arena.allocate(8);
            srcPoint.set(ValueLayout.JAVA_INT, 0, srcX);
            srcPoint.set(ValueLayout.JAVA_INT, 4, srcY);

            // BLENDFUNCTION structure (4 bytes, pass as pointer)
            MemorySegment blend = arena.allocate(4);
            blend.set(ValueLayout.JAVA_BYTE, 0, (byte) 0);    // BlendOp = AC_SRC_OVER
            blend.set(ValueLayout.JAVA_BYTE, 1, (byte) 0);    // BlendFlags = 0
            blend.set(ValueLayout.JAVA_BYTE, 2, (byte) 255);  // SourceConstantAlpha = 255
            blend.set(ValueLayout.JAVA_BYTE, 3, (byte) 1);    // AlphaFormat = AC_SRC_ALPHA

            // Convert hwnd long to MemorySegment
            MemorySegment hwndSeg = MemorySegment.ofAddress(hwnd);

            int result = (int) updateLayeredWindow.invokeExact(
                    hwndSeg,
                    MemorySegment.NULL,  // hdcDst (NULL = use screen DC)
                    MemorySegment.NULL,  // pptDst (NULL = use existing position)
                    size,
                    hdcSrc,
                    srcPoint,
                    0,                   // crKey (not used with ULW_ALPHA)
                    blend,
                    ULW_ALPHA
            );
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("UpdateLayeredWindow failed", t);
        }
    }

    /**
     * Get extended window style.
     *
     * @param hwnd   Window handle
     * @param nIndex Index of value to retrieve (e.g., GWL_EXSTYLE)
     * @return The requested value
     */
    public static int GetWindowLong(long hwnd, int nIndex) {
        try {
            MemorySegment hwndSeg = MemorySegment.ofAddress(hwnd);
            return (int) getWindowLongW.invokeExact(hwndSeg, nIndex);
        } catch (Throwable t) {
            throw new RuntimeException("GetWindowLongW failed", t);
        }
    }

    /**
     * Set extended window style.
     *
     * @param hwnd       Window handle
     * @param nIndex     Index of value to set (e.g., GWL_EXSTYLE)
     * @param dwNewLong  New value
     * @return Previous value
     */
    public static int SetWindowLong(long hwnd, int nIndex, int dwNewLong) {
        try {
            MemorySegment hwndSeg = MemorySegment.ofAddress(hwnd);
            return (int) setWindowLongW.invokeExact(hwndSeg, nIndex, dwNewLong);
        } catch (Throwable t) {
            throw new RuntimeException("SetWindowLongW failed", t);
        }
    }

    /**
     * Set window position and size.
     *
     * @param hwnd            Window handle
     * @param hWndInsertAfter Z-order (use HWND_TOPMOST, HWND_TOP, or another window handle)
     * @param x               X position
     * @param y               Y position
     * @param cx              Width (ignored if SWP_NOSIZE)
     * @param cy              Height (ignored if SWP_NOSIZE)
     * @param uFlags          Positioning flags (SWP_*)
     * @return true if successful
     */
    public static boolean SetWindowPos(long hwnd, long hWndInsertAfter,
            int x, int y, int cx, int cy, int uFlags) {
        try {
            MemorySegment hwndSeg = MemorySegment.ofAddress(hwnd);
            MemorySegment insertAfterSeg = MemorySegment.ofAddress(hWndInsertAfter);
            int result = (int) setWindowPos.invokeExact(
                    hwndSeg, insertAfterSeg, x, y, cx, cy, uFlags);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("SetWindowPos failed", t);
        }
    }

    /**
     * Get the client area dimensions of a window in physical pixels.
     *
     * @param hwnd Window handle
     * @return int[4] with {left, top, right, bottom} or null on failure.
     *         For client rect, left and top are always 0, so width = right, height = bottom.
     */
    public static int[] GetClientRect(long hwnd) {
        try (Arena arena = Arena.ofConfined()) {
            // RECT struct: four 32-bit LONGs (left, top, right, bottom)
            MemorySegment rect = arena.allocate(16);  // 4 * 4 bytes
            MemorySegment hwndSeg = MemorySegment.ofAddress(hwnd);
            int result = (int) getClientRect.invokeExact(hwndSeg, rect);
            if (result != 0) {
                int left = rect.get(ValueLayout.JAVA_INT, 0);
                int top = rect.get(ValueLayout.JAVA_INT, 4);
                int right = rect.get(ValueLayout.JAVA_INT, 8);
                int bottom = rect.get(ValueLayout.JAVA_INT, 12);
                return new int[] { left, top, right, bottom };
            }
            return null;
        } catch (Throwable t) {
            throw new RuntimeException("GetClientRect failed", t);
        }
    }

    /**
     * Convert screen coordinates to client coordinates.
     *
     * @param hwnd Window handle
     * @param screenX Screen X coordinate
     * @param screenY Screen Y coordinate
     * @return int[2] with {clientX, clientY} or null on failure
     */
    public static int[] ScreenToClient(long hwnd, int screenX, int screenY) {
        try (Arena arena = Arena.ofConfined()) {
            // POINT struct: two 32-bit LONGs (x, y)
            MemorySegment point = arena.allocate(8);  // 2 * 4 bytes
            point.set(ValueLayout.JAVA_INT, 0, screenX);
            point.set(ValueLayout.JAVA_INT, 4, screenY);
            MemorySegment hwndSeg = MemorySegment.ofAddress(hwnd);
            int result = (int) screenToClient.invokeExact(hwndSeg, point);
            if (result != 0) {
                int clientX = point.get(ValueLayout.JAVA_INT, 0);
                int clientY = point.get(ValueLayout.JAVA_INT, 4);
                return new int[] { clientX, clientY };
            }
            return null;
        } catch (Throwable t) {
            throw new RuntimeException("ScreenToClient failed", t);
        }
    }

    private static MemorySegment allocateWideString(Arena arena, String str) {
        byte[] bytes = str.getBytes(StandardCharsets.UTF_16LE);
        MemorySegment segment = arena.allocate(bytes.length + 2);
        segment.copyFrom(MemorySegment.ofArray(bytes));
        return segment;
    }

    // ── Keyboard State API ─────────────────────────────────────────

    /**
     * Get the state of a virtual key.
     * If the high-order bit is 1, the key is down.
     * If the low-order bit is 1, the key is toggled on (for toggle keys like Caps Lock).
     *
     * @param vkCode Virtual key code (e.g., VK_SHIFT, VK_CONTROL, VK_MENU)
     * @return Key state (check high bit with & 0x8000 for down state)
     */
    public static short GetKeyState(int vkCode) {
        try {
            return (short) getKeyState.invokeExact(vkCode);
        } catch (Throwable t) {
            throw new RuntimeException("GetKeyState failed", t);
        }
    }

    // ── Keyboard Hook API ─────────────────────────────────────────

    /**
     * Install a low-level keyboard hook.
     *
     * @param callbackStub Upcall stub for the LowLevelKeyboardProc callback
     * @return Hook handle, or NULL if failed
     */
    public static MemorySegment SetWindowsHookEx(int idHook, MemorySegment callbackStub) {
        try {
            // Get module handle for current process (NULL)
            MemorySegment hMod = (MemorySegment) getModuleHandleW.invokeExact(MemorySegment.NULL);

            return (MemorySegment) setWindowsHookExW.invokeExact(
                    idHook,
                    callbackStub,
                    hMod,
                    0  // dwThreadId = 0 for all threads (required for WH_KEYBOARD_LL)
            );
        } catch (Throwable t) {
            throw new RuntimeException("SetWindowsHookExW failed", t);
        }
    }

    /**
     * Remove a previously installed hook.
     *
     * @param hookHandle Hook handle from SetWindowsHookEx
     * @return true if successful
     */
    public static boolean UnhookWindowsHookEx(MemorySegment hookHandle) {
        try {
            int result = (int) unhookWindowsHookEx.invokeExact(hookHandle);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("UnhookWindowsHookEx failed", t);
        }
    }

    /**
     * Pass the hook information to the next hook in the chain.
     *
     * @param hookHandle Hook handle (can be NULL for low-level hooks)
     * @param nCode      Hook code
     * @param wParam     Message type (WM_KEYDOWN, etc.)
     * @param lParam     Pointer to KBDLLHOOKSTRUCT
     * @return Result from next hook
     */
    public static long CallNextHookEx(MemorySegment hookHandle, int nCode, long wParam, long lParam) {
        try {
            return (long) callNextHookEx.invokeExact(hookHandle, nCode, wParam, lParam);
        } catch (Throwable t) {
            throw new RuntimeException("CallNextHookEx failed", t);
        }
    }

    /**
     * Read the virtual key code from a KBDLLHOOKSTRUCT pointer.
     * KBDLLHOOKSTRUCT layout:
     *   DWORD vkCode      (offset 0)
     *   DWORD scanCode    (offset 4)
     *   DWORD flags       (offset 8)
     *   DWORD time        (offset 12)
     *   ULONG_PTR dwExtraInfo (offset 16)
     *
     * @param lParam Pointer to KBDLLHOOKSTRUCT (from hook callback)
     * @return Virtual key code
     */
    public static int GetVkCodeFromKBDLLHOOKSTRUCT(long lParam) {
        MemorySegment struct = MemorySegment.ofAddress(lParam).reinterpret(24);
        return struct.get(ValueLayout.JAVA_INT, 0);
    }

    /**
     * Get the native linker for creating upcall stubs.
     */
    public static Linker getLinker() {
        return LINKER;
    }
}
