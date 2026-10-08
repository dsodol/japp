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
 * <p>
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
    public static final int VK_RETURN = 0x0D;
    // Sided modifiers, as reported by WH_KEYBOARD_LL hooks
    public static final int VK_LSHIFT = 0xA0;
    public static final int VK_RSHIFT = 0xA1;
    public static final int VK_LCONTROL = 0xA2;
    public static final int VK_RCONTROL = 0xA3;
    public static final int VK_LMENU = 0xA4;
    public static final int VK_RMENU = 0xA5;
    public static final int WM_KEYDOWN = 0x0100;
    public static final int WM_KEYUP = 0x0101;
    public static final int WM_SYSKEYDOWN = 0x0104;
    public static final int WM_SYSKEYUP = 0x0105;

    // BLENDFUNCTION packed as int: BlendOp=0, BlendFlags=0, SourceConstantAlpha=255, AlphaFormat=1
    // Layout: [BlendOp, BlendFlags, SourceConstantAlpha, AlphaFormat] in little-endian
    public static final int BLENDFUNCTION_PER_PIXEL_ALPHA = (1 << 24) | (255 << 16);  // AC_SRC_ALPHA=1, alpha=255

    // Window styles
    public static final int WS_CHILD = 0x40000000;
    public static final int WS_VISIBLE = 0x10000000;

    // Window class styles
    public static final int CS_DBLCLKS = 0x0008;

    // Window messages
    public static final int WM_DESTROY = 0x0002;
    public static final int WM_CLOSE = 0x0010;
    public static final int WM_SIZE = 0x0005;
    public static final int WM_PAINT = 0x000F;
    public static final int WM_ERASEBKGND = 0x0014;
    public static final int WM_SETFONT = 0x0030;
    public static final int WM_GETFONT = 0x0031;
    public static final int WM_MOUSEACTIVATE = 0x0021;
    public static final int WM_COMMAND = 0x0111;
    public static final int WM_NOTIFY = 0x004E;
    public static final int WM_LBUTTONDOWN = 0x0201;
    public static final int WM_LBUTTONDBLCLK = 0x0203;
    public static final int WM_CONTEXTMENU = 0x007B;

    // WM_APP base for custom messages (tray icon callback etc.)
    public static final int WM_APP = 0x8000;
    public static final int WM_TRAYICON = WM_APP + 1;

    // WM_SIZE wParam values
    public static final int SIZE_MINIMIZED = 1;

    // ShowWindow commands (additions)
    public static final int SW_HIDE = 0;
    public static final int SW_MINIMIZE = 6;
    public static final int SW_MAXIMIZE = 3;

    // Edit control notifications (in WM_COMMAND HIWORD(wParam))
    public static final int EN_CHANGE = 0x0300;

    // Button notifications
    public static final int BN_CLICKED = 0;

    // Edit control styles
    public static final int ES_AUTOHSCROLL = 0x0080;
    public static final int ES_MULTILINE = 0x0004;
    public static final int ES_WANTRETURN = 0x1000;

    // Window styles (additions)
    public static final int WS_VSCROLL = 0x00200000;
    public static final int WS_TABSTOP = 0x00010000;
    public static final int WS_BORDER = 0x00800000;
    public static final int WS_OVERLAPPEDWINDOW = 0x00CF0000;
    public static final int WS_CAPTION = 0x00C00000;
    public static final int WS_SYSMENU = 0x00080000;

    // GetSystemMetrics indices
    public static final int SM_CXSCREEN = 0;
    public static final int SM_CYSCREEN = 1;

    // ListView styles
    public static final int LVS_REPORT = 0x0001;
    public static final int LVS_SINGLESEL = 0x0004;
    public static final int LVS_SHOWSELALWAYS = 0x0008;

    // ListView extended styles
    public static final int LVS_EX_FULLROWSELECT = 0x0020;
    public static final int LVS_EX_GRIDLINES = 0x0001;

    // ListView messages
    public static final int LVM_FIRST = 0x1000;
    public static final int LVM_INSERTCOLUMNW = LVM_FIRST + 97;
    public static final int LVM_INSERTITEMW = LVM_FIRST + 77;
    public static final int LVM_SETITEMW = LVM_FIRST + 76;
    public static final int LVM_DELETEALLITEMS = LVM_FIRST + 9;
    public static final int LVM_DELETEITEM = LVM_FIRST + 8;
    public static final int LVM_GETCOLUMNWIDTH = LVM_FIRST + 29;
    public static final int LVM_SETCOLUMNWIDTH = LVM_FIRST + 30;
    public static final int LVM_GETSELECTEDCOUNT = LVM_FIRST + 50;
    public static final int LVM_GETNEXTITEM = LVM_FIRST + 12;
    public static final int LVM_GETITEMCOUNT = LVM_FIRST + 4;
    public static final int LVM_SETEXTENDEDLISTVIEWSTYLE = LVM_FIRST + 54;

    // ListView item search flags (for LVM_GETNEXTITEM)
    public static final int LVNI_SELECTED = 0x0002;

    // LVCOLUMN mask flags
    public static final int LVCF_FMT = 0x0001;
    public static final int LVCF_WIDTH = 0x0002;
    public static final int LVCF_TEXT = 0x0004;

    // LVCOLUMN format
    public static final int LVCFMT_LEFT = 0x0000;

    // LVITEM mask flags
    public static final int LVIF_TEXT = 0x0001;

    // ListView notifications (in WM_NOTIFY)
    public static final int LVN_FIRST = -100;
    public static final int LVN_ITEMCHANGED = LVN_FIRST - 1;
    public static final int LVN_COLUMNCLICK = LVN_FIRST - 8;

    // Common notifications
    public static final int NM_FIRST = 0;
    public static final int NM_DBLCLK = NM_FIRST - 3;

    // Header notifications (column resize)
    public static final int HDN_FIRST = -300;
    public static final int HDN_ENDTRACKW = HDN_FIRST - 27;

    // NMHDR struct offsets on x64: hwndFrom(8) + idFrom(8) + code(4) + pad(4) = 24
    public static final int NMHDR_SIZE = 24;
    public static final int NMHDR_HWND_FROM = 0;
    public static final int NMHDR_ID_FROM = 8;
    public static final int NMHDR_CODE = 16;

    // LVCOLUMNW struct on x64: mask(4) + fmt(4) + cx(4) + pad(4) + pszText(8) + cchTextMax(4) + iSubItem(4) + ... = 88
    public static final int LVCOLUMNW_SIZE = 88;

    // LVITEMW struct on x64: mask(4) + iItem(4) + iSubItem(4) + state(4) + stateMask(4) + pad(4) + pszText(8) + cchTextMax(4) + ... = 88
    public static final int LVITEMW_SIZE = 88;

    // WINDOWPLACEMENT struct on x64: length(4) + flags(4) + showCmd(4) + ptMinPosition(8) + ptMaxPosition(8) + rcNormalPosition(16) = 44
    public static final int WINDOWPLACEMENT_SIZE = 44;

    // GetStockObject constants (gdi32)
    public static final int DEFAULT_GUI_FONT = 17;

    // InitCommonControlsEx class flags
    public static final int ICC_LISTVIEW_CLASSES = 0x0001;

    // INITCOMMONCONTROLSEX struct: dwSize(4) + dwICC(4) = 8
    public static final int INITCOMMONCONTROLSEX_SIZE = 8;

    // Menu flags
    public static final int MF_STRING = 0x00000000;
    public static final int MF_POPUP = 0x00000010;
    public static final int MF_SEPARATOR = 0x00000800;
    public static final int TPM_RETURNCMD = 0x0100;
    public static final int TPM_NONOTIFY = 0x0080;

    // Checkbox styles and messages
    public static final int BS_AUTOCHECKBOX = 0x0003;
    public static final int BM_GETCHECK = 0x00F0;
    public static final int BM_SETCHECK = 0x00F1;
    public static final int BST_UNCHECKED = 0x0000;
    public static final int BST_CHECKED = 0x0001;

    // SendInput constants
    public static final int INPUT_KEYBOARD = 1;
    public static final int KEYEVENTF_UNICODE = 0x0004;
    public static final int KEYEVENTF_KEYUP = 0x0002;
    public static final int KEYEVENTF_EXTENDEDKEY = 0x0001;
    public static final int INPUT_SIZE = 40;  // sizeof(INPUT) on x64

    // MapVirtualKey map types
    public static final int MAPVK_VK_TO_VSC = 0;
    public static final int MAPVK_VK_TO_CHAR = 2;

    // MSG struct size on x64: HWND(8) + UINT(4) + pad(4) + WPARAM(8) + LPARAM(8) + DWORD(4) + POINT(8) + pad(4) = 48
    public static final int MSG_SIZE = 48;

    // WM_MOUSEACTIVATE return values
    public static final int MA_NOACTIVATE = 0x0003;

    // WNDCLASSEXW struct size on x64
    public static final int WNDCLASSEXW_SIZE = 80;

    // Window procedure descriptor: LRESULT CALLBACK WndProc(HWND, UINT, WPARAM, LPARAM)
    public static final FunctionDescriptor WNDPROC_DESCRIPTOR = FunctionDescriptor.of(
            ValueLayout.JAVA_LONG,   // LRESULT return
            ValueLayout.JAVA_LONG,   // HWND
            ValueLayout.JAVA_INT,    // UINT msg
            ValueLayout.JAVA_LONG,   // WPARAM
            ValueLayout.JAVA_LONG    // LPARAM
    );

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
    private static final MethodHandle registerClassExW;
    private static final MethodHandle createWindowExW;
    private static final MethodHandle defWindowProcW;
    private static final MethodHandle destroyWindow;
    private static final MethodHandle getForegroundWindow;
    private static final MethodHandle moveWindow;
    private static final MethodHandle setWindowTextW;
    private static final MethodHandle getMessageW;
    private static final MethodHandle translateMessage;
    private static final MethodHandle dispatchMessageW;
    private static final MethodHandle postQuitMessage;
    private static final MethodHandle sendInput;
    private static final MethodHandle mapVirtualKeyW;
    private static final MethodHandle getWindowThreadProcessId;

    // New bindings for Win32 foundation
    private static final MethodHandle sendMessageW;
    private static final MethodHandle enableWindow;
    private static final MethodHandle getWindowPlacement;
    private static final MethodHandle setWindowPlacement;
    private static final MethodHandle getWindowRect;
    private static final MethodHandle isZoomed;
    private static final MethodHandle invalidateRect;
    private static final MethodHandle createMenu;
    private static final MethodHandle setMenu;
    private static final MethodHandle createPopupMenu;
    private static final MethodHandle appendMenuW;
    private static final MethodHandle trackPopupMenu;
    private static final MethodHandle destroyMenu;
    private static final MethodHandle getCursorPos;
    private static final MethodHandle getSystemMetrics;
    private static final MethodHandle adjustWindowRectEx;
    private static final MethodHandle loadIconW;
    private static final MethodHandle postMessageW;

    // GDI32 bindings
    private static final MethodHandle getStockObject;

    // Comctl32 binding
    private static final MethodHandle initCommonControlsEx;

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

        // ATOM RegisterClassExW(const WNDCLASSEXW *lpwcx)
        registerClassExW = LINKER.downcallHandle(
                USER32.find("RegisterClassExW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_SHORT, // ATOM return (WORD)
                        ValueLayout.ADDRESS     // lpwcx
                )
        );

        // HWND CreateWindowExW(DWORD exStyle, LPCWSTR className, LPCWSTR windowName,
        //   DWORD style, int x, int y, int w, int h, HWND parent, HMENU menu, HINSTANCE inst, LPVOID param)
        createWindowExW = LINKER.downcallHandle(
                USER32.find("CreateWindowExW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_LONG,  // HWND return
                        ValueLayout.JAVA_INT,   // dwExStyle
                        ValueLayout.ADDRESS,    // lpClassName
                        ValueLayout.ADDRESS,    // lpWindowName
                        ValueLayout.JAVA_INT,   // dwStyle
                        ValueLayout.JAVA_INT,   // X
                        ValueLayout.JAVA_INT,   // Y
                        ValueLayout.JAVA_INT,   // nWidth
                        ValueLayout.JAVA_INT,   // nHeight
                        ValueLayout.JAVA_LONG,  // hWndParent
                        ValueLayout.JAVA_LONG,  // hMenu
                        ValueLayout.JAVA_LONG,  // hInstance
                        ValueLayout.JAVA_LONG   // lpParam
                )
        );

        // LRESULT DefWindowProcW(HWND hWnd, UINT Msg, WPARAM wParam, LPARAM lParam)
        defWindowProcW = LINKER.downcallHandle(
                USER32.find("DefWindowProcW").orElseThrow(),
                WNDPROC_DESCRIPTOR
        );

        // BOOL DestroyWindow(HWND hWnd)
        destroyWindow = LINKER.downcallHandle(
                USER32.find("DestroyWindow").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG   // hWnd
                )
        );

        // HWND GetForegroundWindow()
        getForegroundWindow = LINKER.downcallHandle(
                USER32.find("GetForegroundWindow").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_LONG   // HWND return
                )
        );

        // BOOL MoveWindow(HWND hWnd, int X, int Y, int nWidth, int nHeight, BOOL bRepaint)
        moveWindow = LINKER.downcallHandle(
                USER32.find("MoveWindow").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.JAVA_INT,   // X
                        ValueLayout.JAVA_INT,   // Y
                        ValueLayout.JAVA_INT,   // nWidth
                        ValueLayout.JAVA_INT,   // nHeight
                        ValueLayout.JAVA_INT    // bRepaint
                )
        );

        // BOOL SetWindowTextW(HWND hWnd, LPCWSTR lpString)
        setWindowTextW = LINKER.downcallHandle(
                USER32.find("SetWindowTextW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.ADDRESS     // lpString
                )
        );

        // BOOL GetMessageW(LPMSG lpMsg, HWND hWnd, UINT wMsgFilterMin, UINT wMsgFilterMax)
        getMessageW = LINKER.downcallHandle(
                USER32.find("GetMessageW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return (-1, 0, or nonzero)
                        ValueLayout.ADDRESS,    // lpMsg
                        ValueLayout.JAVA_LONG,  // hWnd (0 for all)
                        ValueLayout.JAVA_INT,   // wMsgFilterMin
                        ValueLayout.JAVA_INT    // wMsgFilterMax
                )
        );

        // BOOL TranslateMessage(const MSG *lpMsg)
        translateMessage = LINKER.downcallHandle(
                USER32.find("TranslateMessage").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // lpMsg
                )
        );

        // LRESULT DispatchMessageW(const MSG *lpMsg)
        dispatchMessageW = LINKER.downcallHandle(
                USER32.find("DispatchMessageW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_LONG,  // LRESULT return
                        ValueLayout.ADDRESS     // lpMsg
                )
        );

        // void PostQuitMessage(int nExitCode)
        postQuitMessage = LINKER.downcallHandle(
                USER32.find("PostQuitMessage").orElseThrow(),
                FunctionDescriptor.ofVoid(
                        ValueLayout.JAVA_INT    // nExitCode
                )
        );

        // UINT MapVirtualKeyW(UINT uCode, UINT uMapType)
        mapVirtualKeyW = LINKER.downcallHandle(
                USER32.find("MapVirtualKeyW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // UINT return
                        ValueLayout.JAVA_INT,   // uCode
                        ValueLayout.JAVA_INT    // uMapType
                )
        );

        // DWORD GetWindowThreadProcessId(HWND hWnd, LPDWORD lpdwProcessId)
        getWindowThreadProcessId = LINKER.downcallHandle(
                USER32.find("GetWindowThreadProcessId").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // DWORD thread id return
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.ADDRESS     // lpdwProcessId
                )
        );

        // UINT SendInput(UINT cInputs, LPINPUT pInputs, int cbSize)
        sendInput = LINKER.downcallHandle(
                USER32.find("SendInput").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // UINT return (number of events inserted)
                        ValueLayout.JAVA_INT,   // cInputs
                        ValueLayout.ADDRESS,    // pInputs
                        ValueLayout.JAVA_INT    // cbSize
                )
        );

        // LRESULT SendMessageW(HWND hWnd, UINT Msg, WPARAM wParam, LPARAM lParam)
        sendMessageW = LINKER.downcallHandle(
                USER32.find("SendMessageW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_LONG,  // LRESULT return
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.JAVA_INT,   // Msg
                        ValueLayout.JAVA_LONG,  // wParam
                        ValueLayout.JAVA_LONG   // lParam
                )
        );

        // BOOL EnableWindow(HWND hWnd, BOOL bEnable)
        enableWindow = LINKER.downcallHandle(
                USER32.find("EnableWindow").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return (was previously disabled)
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.JAVA_INT    // bEnable
                )
        );

        // BOOL GetWindowPlacement(HWND hWnd, WINDOWPLACEMENT *lpwndpl)
        getWindowPlacement = LINKER.downcallHandle(
                USER32.find("GetWindowPlacement").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.ADDRESS     // lpwndpl
                )
        );

        // BOOL SetWindowPlacement(HWND hWnd, const WINDOWPLACEMENT *lpwndpl)
        setWindowPlacement = LINKER.downcallHandle(
                USER32.find("SetWindowPlacement").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.ADDRESS     // lpwndpl
                )
        );

        // BOOL GetWindowRect(HWND hWnd, LPRECT lpRect)
        getWindowRect = LINKER.downcallHandle(
                USER32.find("GetWindowRect").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.ADDRESS     // lpRect (RECT: left, top, right, bottom)
                )
        );

        // BOOL IsZoomed(HWND hWnd)
        isZoomed = LINKER.downcallHandle(
                USER32.find("IsZoomed").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG   // hWnd
                )
        );

        // BOOL InvalidateRect(HWND hWnd, const RECT *lpRect, BOOL bErase)
        invalidateRect = LINKER.downcallHandle(
                USER32.find("InvalidateRect").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.ADDRESS,    // lpRect (NULL for entire client area)
                        ValueLayout.JAVA_INT    // bErase
                )
        );

        // HMENU CreateMenu()
        createMenu = LINKER.downcallHandle(
                USER32.find("CreateMenu").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_LONG   // HMENU return
                )
        );

        // BOOL SetMenu(HWND hWnd, HMENU hMenu)
        setMenu = LINKER.downcallHandle(
                USER32.find("SetMenu").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.JAVA_LONG   // hMenu
                )
        );

        // HMENU CreatePopupMenu()
        createPopupMenu = LINKER.downcallHandle(
                USER32.find("CreatePopupMenu").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_LONG   // HMENU return
                )
        );

        // BOOL AppendMenuW(HMENU hMenu, UINT uFlags, UINT_PTR uIDNewItem, LPCWSTR lpNewItem)
        appendMenuW = LINKER.downcallHandle(
                USER32.find("AppendMenuW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG,  // hMenu
                        ValueLayout.JAVA_INT,   // uFlags
                        ValueLayout.JAVA_LONG,  // uIDNewItem
                        ValueLayout.ADDRESS     // lpNewItem
                )
        );

        // BOOL TrackPopupMenu(HMENU hMenu, UINT uFlags, int x, int y, int nReserved, HWND hWnd, const RECT *prcRect)
        trackPopupMenu = LINKER.downcallHandle(
                USER32.find("TrackPopupMenu").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // int return (menu item id, or 0)
                        ValueLayout.JAVA_LONG,  // hMenu
                        ValueLayout.JAVA_INT,   // uFlags
                        ValueLayout.JAVA_INT,   // x
                        ValueLayout.JAVA_INT,   // y
                        ValueLayout.JAVA_INT,   // nReserved (must be 0)
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.ADDRESS     // prcRect (NULL)
                )
        );

        // BOOL DestroyMenu(HMENU hMenu)
        destroyMenu = LINKER.downcallHandle(
                USER32.find("DestroyMenu").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG   // hMenu
                )
        );

        // BOOL GetCursorPos(LPPOINT lpPoint)
        getCursorPos = LINKER.downcallHandle(
                USER32.find("GetCursorPos").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // lpPoint
                )
        );

        // int GetSystemMetrics(int nIndex)
        getSystemMetrics = LINKER.downcallHandle(
                USER32.find("GetSystemMetrics").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // int return
                        ValueLayout.JAVA_INT    // nIndex
                )
        );

        // BOOL AdjustWindowRectEx(LPRECT lpRect, DWORD dwStyle, BOOL bMenu, DWORD dwExStyle)
        adjustWindowRectEx = LINKER.downcallHandle(
                USER32.find("AdjustWindowRectEx").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,           // BOOL return
                        ValueLayout.ADDRESS,            // LPRECT
                        ValueLayout.JAVA_INT,           // dwStyle
                        ValueLayout.JAVA_INT,           // bMenu
                        ValueLayout.JAVA_INT            // dwExStyle
                )
        );

        // HICON LoadIconW(HINSTANCE hInstance, LPCWSTR lpIconName)
        loadIconW = LINKER.downcallHandle(
                USER32.find("LoadIconW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_LONG,  // HICON return
                        ValueLayout.JAVA_LONG,  // hInstance
                        ValueLayout.JAVA_LONG   // lpIconName (can be MAKEINTRESOURCE)
                )
        );

        // BOOL PostMessageW(HWND hWnd, UINT Msg, WPARAM wParam, LPARAM lParam)
        postMessageW = LINKER.downcallHandle(
                USER32.find("PostMessageW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.JAVA_LONG,  // hWnd
                        ValueLayout.JAVA_INT,   // Msg
                        ValueLayout.JAVA_LONG,  // wParam
                        ValueLayout.JAVA_LONG   // lParam
                )
        );

        // GDI32: HGDIOBJ GetStockObject(int i)
        SymbolLookup gdi32 = SymbolLookup.libraryLookup("gdi32", Arena.global());
        getStockObject = LINKER.downcallHandle(
                gdi32.find("GetStockObject").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_LONG,  // HGDIOBJ return
                        ValueLayout.JAVA_INT    // fnObject
                )
        );

        // Comctl32: BOOL InitCommonControlsEx(const INITCOMMONCONTROLSEX *picce)
        SymbolLookup comctl32 = SymbolLookup.libraryLookup("comctl32", Arena.global());
        initCommonControlsEx = LINKER.downcallHandle(
                comctl32.find("InitCommonControlsEx").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // picce
                )
        );

    }

    private User32() {
    }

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

    // MessageBox button return values
    public static final int IDYES = 6;
    public static final int IDNO = 7;
    public static final int MB_YESNO = 0x00000004;
    public static final int MB_ICONQUESTION = 0x00000020;

    /**
     * Show a Yes/No message box with an owner window.
     *
     * @return IDYES (6) or IDNO (7)
     */
    public static int MessageBoxYesNo(long hWndOwner, String title, String message) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment titleSeg = allocateWideString(arena, title);
            MemorySegment msgSeg = allocateWideString(arena, message);
            return (int) messageBoxW.invokeExact(
                    MemorySegment.ofAddress(hWndOwner),
                    msgSeg,
                    titleSeg,
                    MB_YESNO | MB_ICONQUESTION
            );
        } catch (Throwable t) {
            throw new RuntimeException("MessageBoxW failed", t);
        }
    }

    /**
     * Get physical cursor position (not affected by DPI virtualization).
     *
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
                return new int[]{x, y};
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
     * @param hwnd   Window handle (must have WS_EX_LAYERED style)
     * @param hdcSrc Source device context containing the bitmap
     * @param width  Width of the layered window content
     * @param height Height of the layered window content
     * @param srcX   X offset in source DC (usually 0)
     * @param srcY   Y offset in source DC (usually 0)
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
     * @param hwnd      Window handle
     * @param nIndex    Index of value to set (e.g., GWL_EXSTYLE)
     * @param dwNewLong New value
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
     * For client rect, left and top are always 0, so width = right, height = bottom.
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
                return new int[]{left, top, right, bottom};
            }
            return null;
        } catch (Throwable t) {
            throw new RuntimeException("GetClientRect failed", t);
        }
    }

    /**
     * Convert screen coordinates to client coordinates.
     *
     * @param hwnd    Window handle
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
                return new int[]{clientX, clientY};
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
     * DWORD vkCode      (offset 0)
     * DWORD scanCode    (offset 4)
     * DWORD flags       (offset 8)
     * DWORD time        (offset 12)
     * ULONG_PTR dwExtraInfo (offset 16)
     *
     * @param lParam Pointer to KBDLLHOOKSTRUCT (from hook callback)
     * @return Virtual key code
     */
    public static int GetVkCodeFromKBDLLHOOKSTRUCT(long lParam) {
        MemorySegment struct = MemorySegment.ofAddress(lParam).reinterpret(24);
        return struct.get(ValueLayout.JAVA_INT, 0);
    }

    /**
     * Read dwExtraInfo (offset 16) from a KBDLLHOOKSTRUCT pointer.
     * Lets a hook recognise input its own process injected with a tag.
     */
    public static long GetExtraInfoFromKBDLLHOOKSTRUCT(long lParam) {
        MemorySegment struct = MemorySegment.ofAddress(lParam).reinterpret(24);
        return struct.get(ValueLayout.JAVA_LONG, 16);
    }

    /**
     * Get the native linker for creating upcall stubs.
     */
    public static Linker getLinker() {
        return LINKER;
    }

    // ── Window Text API ────────────────────────────────────────

    /**
     * Set the title bar text of a window.
     */
    public static boolean SetWindowText(long hWnd, String text) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment textSeg = allocateWideString(arena, text);
            int result = (int) setWindowTextW.invokeExact(hWnd, textSeg);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("SetWindowTextW failed", t);
        }
    }

    // ── Message Pump API ─────────────────────────────────────────

    /**
     * Run a standard Win32 message loop. Blocks until WM_QUIT.
     *
     * @param msgBuffer Pre-allocated MSG struct (MSG_SIZE bytes, from a shared Arena)
     */
    public static void RunMessageLoop(MemorySegment msgBuffer) {
        try {
            while (true) {
                int ret = (int) getMessageW.invokeExact(msgBuffer, 0L, 0, 0);
                if (ret == 0 || ret == -1) {
                    break;  // WM_QUIT or error
                }
                int ignored1 = (int) translateMessage.invokeExact(msgBuffer);
                long ignored2 = (long) dispatchMessageW.invokeExact(msgBuffer);
            }
        } catch (Throwable t) {
            throw new RuntimeException("Message loop failed", t);
        }
    }

    /**
     * Post WM_QUIT to exit the message loop.
     */
    public static void PostQuitMessage(int exitCode) {
        try {
            postQuitMessage.invokeExact(exitCode);
        } catch (Throwable t) {
            throw new RuntimeException("PostQuitMessage failed", t);
        }
    }

    // ── SendInput API ────────────────────────────────────────────

    /**
     * Send synthetic input events.
     *
     * @param count  Number of INPUT structures
     * @param inputs Pointer to array of INPUT structs
     * @return Number of events successfully inserted
     */
    public static int SendInput(int count, MemorySegment inputs) {
        try {
            return (int) sendInput.invokeExact(count, inputs, INPUT_SIZE);
        } catch (Throwable t) {
            throw new RuntimeException("SendInput failed", t);
        }
    }

    /**
     * Send a string as synthetic Unicode keyboard input.
     * Each character is sent as a KEYEVENTF_UNICODE key-down + key-up pair.
     *
     * @param text The text to type
     * @return Number of events successfully inserted
     */
    public static int SendUnicodeString(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }

        // 2 events per character (down + up)
        int eventCount = text.length() * 2;
        long bufferSize = (long) eventCount * INPUT_SIZE;

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment inputs = arena.allocate(bufferSize);

            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                long downOffset = (long) (i * 2) * INPUT_SIZE;
                long upOffset = (long) (i * 2 + 1) * INPUT_SIZE;

                // Key down
                inputs.set(ValueLayout.JAVA_INT, downOffset, INPUT_KEYBOARD);       // type
                inputs.set(ValueLayout.JAVA_SHORT, downOffset + 8, (short) 0);      // wVk = 0
                inputs.set(ValueLayout.JAVA_SHORT, downOffset + 10, (short) ch);    // wScan = char
                inputs.set(ValueLayout.JAVA_INT, downOffset + 12, KEYEVENTF_UNICODE); // dwFlags

                // Key up
                inputs.set(ValueLayout.JAVA_INT, upOffset, INPUT_KEYBOARD);          // type
                inputs.set(ValueLayout.JAVA_SHORT, upOffset + 8, (short) 0);         // wVk = 0
                inputs.set(ValueLayout.JAVA_SHORT, upOffset + 10, (short) ch);       // wScan = char
                inputs.set(ValueLayout.JAVA_INT, upOffset + 12, KEYEVENTF_UNICODE | KEYEVENTF_KEYUP);
            }

            return SendInput(eventCount, inputs);
        }
    }

    /**
     * Send one UTF-16 code unit as a KEYEVENTF_UNICODE key-down + key-up pair in its own
     * SendInput call. Typing text one call per character avoids the dropped and repeated
     * characters large batches can cause (PowerToys Keyboard Manager does the same).
     *
     * @param extraInfo dwExtraInfo tag, so a low-level hook can recognise the event
     * @return Number of events successfully inserted
     */
    public static int SendUnicodeChar(char ch, long extraInfo) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment inputs = arena.allocate(2L * INPUT_SIZE, 8);
            for (int i = 0; i < 2; i++) {
                long offset = (long) i * INPUT_SIZE;
                inputs.set(ValueLayout.JAVA_INT, offset, INPUT_KEYBOARD);                // type
                inputs.set(ValueLayout.JAVA_SHORT, offset + 10, (short) ch);             // wScan = char
                inputs.set(ValueLayout.JAVA_INT, offset + 12,
                        i == 0 ? KEYEVENTF_UNICODE : KEYEVENTF_UNICODE | KEYEVENTF_KEYUP); // dwFlags
                inputs.set(ValueLayout.JAVA_LONG, offset + 24, extraInfo);               // dwExtraInfo
            }
            return SendInput(2, inputs);
        }
    }

    /**
     * Send one virtual-key event. Right Ctrl and right Alt get KEYEVENTF_EXTENDEDKEY.
     *
     * @param extraInfo dwExtraInfo tag, so a low-level hook can recognise the event
     * @return Number of events successfully inserted
     */
    public static int SendKey(int vk, boolean keyUp, long extraInfo) {
        int flags = keyUp ? KEYEVENTF_KEYUP : 0;
        if (vk == VK_RCONTROL || vk == VK_RMENU) {
            flags |= KEYEVENTF_EXTENDEDKEY;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment input = arena.allocate(INPUT_SIZE, 8);
            input.set(ValueLayout.JAVA_INT, 0, INPUT_KEYBOARD);                                   // type
            input.set(ValueLayout.JAVA_SHORT, 8, (short) vk);                                     // wVk
            input.set(ValueLayout.JAVA_SHORT, 10, (short) MapVirtualKey(vk, MAPVK_VK_TO_VSC));    // wScan
            input.set(ValueLayout.JAVA_INT, 12, flags);                                           // dwFlags
            input.set(ValueLayout.JAVA_LONG, 24, extraInfo);                                      // dwExtraInfo
            return SendInput(1, input);
        }
    }

    /**
     * Translate a virtual key with the calling thread's keyboard layout.
     * MAPVK_VK_TO_CHAR gives the unshifted character (letters upper case, dead keys have bit 31 set).
     */
    public static int MapVirtualKey(int code, int mapType) {
        try {
            return (int) mapVirtualKeyW.invokeExact(code, mapType);
        } catch (Throwable t) {
            throw new RuntimeException("MapVirtualKeyW failed", t);
        }
    }

    /**
     * Process id that owns a window, or 0 if the window is invalid.
     */
    public static long GetWindowProcessId(long hWnd) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment pid = arena.allocate(ValueLayout.JAVA_INT);
            int threadId = (int) getWindowThreadProcessId.invokeExact(hWnd, pid);
            return threadId == 0 ? 0 : Integer.toUnsignedLong(pid.get(ValueLayout.JAVA_INT, 0));
        } catch (Throwable t) {
            throw new RuntimeException("GetWindowThreadProcessId failed", t);
        }
    }

    // ── Window Creation API ──────────────────────────────────────

    /**
     * Get the module handle for the current process.
     */
    public static long GetModuleHandle() {
        try {
            MemorySegment result = (MemorySegment) getModuleHandleW.invokeExact(MemorySegment.NULL);
            return result.address();
        } catch (Throwable t) {
            throw new RuntimeException("GetModuleHandleW failed", t);
        }
    }

    /**
     * Register a window class.
     *
     * @param arena       Arena for allocations (must outlive the window class)
     * @param className   Window class name
     * @param style       Class style (e.g., CS_DBLCLKS)
     * @param wndProcStub Upcall stub for the window procedure
     * @return The registered class atom, or 0 on failure
     */
    public static short RegisterClassEx(Arena arena, String className, int style, MemorySegment wndProcStub) {
        try {
            MemorySegment wc = arena.allocate(WNDCLASSEXW_SIZE);

            // cbSize
            wc.set(ValueLayout.JAVA_INT, 0, WNDCLASSEXW_SIZE);
            // style
            wc.set(ValueLayout.JAVA_INT, 4, style);
            // lpfnWndProc
            wc.set(ValueLayout.JAVA_LONG, 8, wndProcStub.address());
            // cbClsExtra
            wc.set(ValueLayout.JAVA_INT, 16, 0);
            // cbWndExtra
            wc.set(ValueLayout.JAVA_INT, 20, 0);
            // hInstance
            wc.set(ValueLayout.JAVA_LONG, 24, GetModuleHandle());
            // hIcon
            wc.set(ValueLayout.JAVA_LONG, 32, 0L);
            // hCursor
            wc.set(ValueLayout.JAVA_LONG, 40, 0L);
            // hbrBackground
            wc.set(ValueLayout.JAVA_LONG, 48, 0L);
            // lpszMenuName
            wc.set(ValueLayout.JAVA_LONG, 56, 0L);
            // lpszClassName
            MemorySegment classNameSeg = allocateWideString(arena, className);
            wc.set(ValueLayout.JAVA_LONG, 64, classNameSeg.address());
            // hIconSm
            wc.set(ValueLayout.JAVA_LONG, 72, 0L);

            return (short) registerClassExW.invokeExact(wc);
        } catch (Throwable t) {
            throw new RuntimeException("RegisterClassExW failed", t);
        }
    }

    /**
     * Create a window.
     *
     * @param exStyle   Extended window style (e.g., WS_EX_NOACTIVATE)
     * @param className Window class name (must be registered)
     * @param style     Window style (e.g., WS_CHILD | WS_VISIBLE)
     * @param x         X position
     * @param y         Y position
     * @param width     Width
     * @param height    Height
     * @param parent    Parent window handle
     * @return Window handle, or 0 on failure
     */
    public static long CreateWindowEx(int exStyle, String className, int style,
                                      int x, int y, int width, int height, long parent) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment classNameSeg = allocateWideString(arena, className);
            return (long) createWindowExW.invokeExact(
                    exStyle,
                    classNameSeg,
                    MemorySegment.NULL,  // no window name
                    style,
                    x, y, width, height,
                    parent,
                    0L,                  // no menu
                    GetModuleHandle(),
                    0L                   // no lpParam
            );
        } catch (Throwable t) {
            throw new RuntimeException("CreateWindowExW failed", t);
        }
    }

    /**
     * Default window procedure.
     */
    public static long DefWindowProc(long hWnd, int msg, long wParam, long lParam) {
        try {
            return (long) defWindowProcW.invokeExact(hWnd, msg, wParam, lParam);
        } catch (Throwable t) {
            throw new RuntimeException("DefWindowProcW failed", t);
        }
    }

    /**
     * Destroy a window.
     */
    public static boolean DestroyWindow(long hWnd) {
        try {
            int result = (int) destroyWindow.invokeExact(hWnd);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("DestroyWindow failed", t);
        }
    }

    /**
     * Get the foreground window handle.
     */
    public static long GetForegroundWindow() {
        try {
            return (long) getForegroundWindow.invokeExact();
        } catch (Throwable t) {
            throw new RuntimeException("GetForegroundWindow failed", t);
        }
    }

    /**
     * Move and resize a window.
     */
    public static boolean MoveWindow(long hWnd, int x, int y, int width, int height, boolean repaint) {
        try {
            int result = (int) moveWindow.invokeExact(hWnd, x, y, width, height, repaint ? 1 : 0);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("MoveWindow failed", t);
        }
    }

    // ── New Win32 Foundation Bindings ────────────────────────────

    /**
     * Send a message to a window or control.
     */
    public static long SendMessage(long hWnd, int msg, long wParam, long lParam) {
        try {
            return (long) sendMessageW.invokeExact(hWnd, msg, wParam, lParam);
        } catch (Throwable t) {
            throw new RuntimeException("SendMessageW failed", t);
        }
    }

    /**
     * Enable or disable a window.
     */
    public static boolean EnableWindow(long hWnd, boolean enable) {
        try {
            int result = (int) enableWindow.invokeExact(hWnd, enable ? 1 : 0);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("EnableWindow failed", t);
        }
    }

    /**
     * Get window placement (position, size, show state).
     * Returns int[5]: {showCmd, normalLeft, normalTop, normalRight, normalBottom}
     */
    public static int[] GetWindowPlacement(long hWnd) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment wp = arena.allocate(WINDOWPLACEMENT_SIZE);
            wp.set(ValueLayout.JAVA_INT, 0, WINDOWPLACEMENT_SIZE); // length field
            int result = (int) getWindowPlacement.invokeExact(hWnd, wp);
            if (result == 0) return null;
            return new int[]{
                    wp.get(ValueLayout.JAVA_INT, 8),   // showCmd
                    wp.get(ValueLayout.JAVA_INT, 28),   // rcNormalPosition.left
                    wp.get(ValueLayout.JAVA_INT, 32),   // rcNormalPosition.top
                    wp.get(ValueLayout.JAVA_INT, 36),   // rcNormalPosition.right
                    wp.get(ValueLayout.JAVA_INT, 40)    // rcNormalPosition.bottom
            };
        } catch (Throwable t) {
            throw new RuntimeException("GetWindowPlacement failed", t);
        }
    }

    /**
     * Set window placement (position, size, show state).
     *
     * @param showCmd SW_SHOW, SW_MAXIMIZE, etc.
     * @param left    normal position left
     * @param top     normal position top
     * @param right   normal position right
     * @param bottom  normal position bottom
     */
    public static boolean SetWindowPlacement(long hWnd, int showCmd, int left, int top, int right, int bottom) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment wp = arena.allocate(WINDOWPLACEMENT_SIZE);
            wp.set(ValueLayout.JAVA_INT, 0, WINDOWPLACEMENT_SIZE); // length
            wp.set(ValueLayout.JAVA_INT, 8, showCmd);
            wp.set(ValueLayout.JAVA_INT, 28, left);    // rcNormalPosition.left
            wp.set(ValueLayout.JAVA_INT, 32, top);     // rcNormalPosition.top
            wp.set(ValueLayout.JAVA_INT, 36, right);   // rcNormalPosition.right
            wp.set(ValueLayout.JAVA_INT, 40, bottom);  // rcNormalPosition.bottom
            int result = (int) setWindowPlacement.invokeExact(hWnd, wp);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("SetWindowPlacement failed", t);
        }
    }

    /**
     * Get window rect in screen coordinates.
     * Returns int[4]: {left, top, right, bottom}
     */
    public static int[] GetWindowRect(long hWnd) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment rect = arena.allocate(16); // RECT: 4 ints
            int result = (int) getWindowRect.invokeExact(hWnd, rect);
            if (result == 0) return null;
            return new int[]{
                    rect.get(ValueLayout.JAVA_INT, 0),   // left
                    rect.get(ValueLayout.JAVA_INT, 4),   // top
                    rect.get(ValueLayout.JAVA_INT, 8),   // right
                    rect.get(ValueLayout.JAVA_INT, 12)   // bottom
            };
        } catch (Throwable t) {
            throw new RuntimeException("GetWindowRect failed", t);
        }
    }

    /**
     * Check if a window is maximized.
     */
    public static boolean IsZoomed(long hWnd) {
        try {
            int result = (int) isZoomed.invokeExact(hWnd);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("IsZoomed failed", t);
        }
    }

    /**
     * Invalidate the entire client area, forcing a repaint.
     */
    public static boolean InvalidateRect(long hWnd, boolean erase) {
        try {
            int result = (int) invalidateRect.invokeExact(hWnd, MemorySegment.NULL, erase ? 1 : 0);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("InvalidateRect failed", t);
        }
    }

    /**
     * Show/hide a window by handle (long).
     */
    public static boolean ShowWindow(long hWnd, int cmdShow) {
        try {
            int result = (int) showWindow.invokeExact(MemorySegment.ofAddress(hWnd), cmdShow);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("ShowWindow failed", t);
        }
    }

    /**
     * Post a message to a window's message queue (non-blocking).
     */
    public static boolean PostMessage(long hWnd, int msg, long wParam, long lParam) {
        try {
            int result = (int) postMessageW.invokeExact(hWnd, msg, wParam, lParam);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("PostMessageW failed", t);
        }
    }

    /**
     * Get the default GUI font handle.
     */
    public static long GetDefaultGuiFont() {
        try {
            return (long) getStockObject.invokeExact(DEFAULT_GUI_FONT);
        } catch (Throwable t) {
            throw new RuntimeException("GetStockObject(DEFAULT_GUI_FONT) failed", t);
        }
    }

    /**
     * Get the height of a font in pixels.
     * Creates a temporary DC, selects the font, measures it, cleans up.
     *
     * @param hFont Font handle (as returned by GetDefaultGuiFont)
     * @return Font height in pixels (tmHeight from TEXTMETRICW)
     */
    public static int GetFontHeight(long hFont) {
        MemorySegment hdc = GDI32.CreateCompatibleDC();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment fontSeg = MemorySegment.ofAddress(hFont);
            MemorySegment oldFont = GDI32.SelectObject(hdc, fontSeg);
            GDI32.TextMetrics tm = GDI32.GetTextMetricsW(hdc, arena);
            GDI32.SelectObject(hdc, oldFont);
            return tm.height();
        } finally {
            GDI32.DeleteDC(hdc);
        }
    }

    /**
     * Set font on a control.
     */
    public static void SetFont(long hWnd, long hFont) {
        SendMessage(hWnd, WM_SETFONT, hFont, 1);
    }

    /**
     * Set checkbox check state.
     */
    public static void SetCheck(long hWnd, boolean checked) {
        SendMessage(hWnd, BM_SETCHECK, checked ? BST_CHECKED : BST_UNCHECKED, 0);
    }

    /**
     * Get checkbox check state.
     */
    public static boolean GetCheck(long hWnd) {
        return SendMessage(hWnd, BM_GETCHECK, 0, 0) == BST_CHECKED;
    }

    /**
     * Initialize common controls (must be called before creating ListView, etc.).
     */
    public static boolean InitCommonControls(int classFlags) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment icc = arena.allocate(INITCOMMONCONTROLSEX_SIZE);
            icc.set(ValueLayout.JAVA_INT, 0, INITCOMMONCONTROLSEX_SIZE);
            icc.set(ValueLayout.JAVA_INT, 4, classFlags);
            int result = (int) initCommonControlsEx.invokeExact(icc);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("InitCommonControlsEx failed", t);
        }
    }

    /**
     * Create a child control (Edit, Button, Static, SysListView32, etc.).
     *
     * @param className Win32 class name (e.g., "EDIT", "BUTTON", "SysListView32")
     * @param text      Initial text (can be empty)
     * @param style     Window style (WS_CHILD | WS_VISIBLE | control-specific styles)
     * @param x,        y       Position relative to parent
     * @param width,    height  Size
     * @param parent    Parent window handle
     * @param id        Control ID (used in WM_COMMAND/WM_NOTIFY)
     * @return Handle to the created control
     */
    public static long CreateChildControl(String className, String text, int style, int exStyle,
                                          int x, int y, int width, int height, long parent, int id) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment classNameSeg = allocateWideString(arena, className);
            MemorySegment textSeg = allocateWideString(arena, text);
            long hInstance = GetModuleHandle();
            return (long) createWindowExW.invokeExact(
                    exStyle,
                    classNameSeg,
                    textSeg,
                    style,
                    x, y, width, height,
                    parent,
                    (long) id,
                    hInstance,
                    0L
            );
        } catch (Throwable t) {
            throw new RuntimeException("CreateChildControl failed for " + className, t);
        }
    }

    /**
     * Read text from a window/control (e.g., Edit control).
     */
    public static String GetWindowText(long hWnd) {
        try (Arena arena = Arena.ofConfined()) {
            int length = (int) getWindowTextLengthW.invokeExact(MemorySegment.ofAddress(hWnd));
            if (length == 0) return "";
            int bufChars = length + 1;
            MemorySegment buffer = arena.allocate((long) bufChars * 2);
            int copied = (int) getWindowTextW.invokeExact(MemorySegment.ofAddress(hWnd), buffer, bufChars);
            if (copied == 0) return "";
            byte[] bytes = buffer.asSlice(0, (long) copied * 2).toArray(ValueLayout.JAVA_BYTE);
            return new String(bytes, StandardCharsets.UTF_16LE);
        } catch (Throwable t) {
            throw new RuntimeException("GetWindowText failed", t);
        }
    }

    // ── ListView helpers ────────────────────────────────────────

    /**
     * Insert a column into a ListView.
     *
     * @param hListView ListView handle
     * @param index     Column index
     * @param text      Column header text
     * @param width     Column width in pixels
     */
    public static void ListView_InsertColumn(long hListView, int index, String text, int width) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment textSeg = allocateWideString(arena, text);
            MemorySegment col = arena.allocate(LVCOLUMNW_SIZE);
            col.set(ValueLayout.JAVA_INT, 0, LVCF_FMT | LVCF_WIDTH | LVCF_TEXT);  // mask
            col.set(ValueLayout.JAVA_INT, 4, LVCFMT_LEFT);                          // fmt
            col.set(ValueLayout.JAVA_INT, 8, width);                                 // cx
            col.set(ValueLayout.ADDRESS, 16, textSeg);                               // pszText (offset 16 on x64: after mask(4)+fmt(4)+cx(4)+pad(4))
            SendMessage(hListView, LVM_INSERTCOLUMNW, index, col.address());
        }
    }

    /**
     * Insert an item (row) into a ListView.
     *
     * @param hListView ListView handle
     * @param index     Row index
     * @param text      Text for column 0
     * @return Index of the inserted item, or -1 on failure
     */
    public static int ListView_InsertItem(long hListView, int index, String text) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment textSeg = allocateWideString(arena, text);
            MemorySegment item = arena.allocate(LVITEMW_SIZE);
            item.set(ValueLayout.JAVA_INT, 0, LVIF_TEXT);       // mask
            item.set(ValueLayout.JAVA_INT, 4, index);           // iItem
            item.set(ValueLayout.JAVA_INT, 8, 0);               // iSubItem
            item.set(ValueLayout.ADDRESS, 24, textSeg);          // pszText (offset 24 on x64: mask(4)+iItem(4)+iSubItem(4)+state(4)+stateMask(4)+pad(4))
            return (int) SendMessage(hListView, LVM_INSERTITEMW, 0, item.address());
        }
    }

    /**
     * Set text for a sub-item (column > 0) of a ListView row.
     */
    public static void ListView_SetItemText(long hListView, int itemIndex, int subItemIndex, String text) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment textSeg = allocateWideString(arena, text);
            MemorySegment item = arena.allocate(LVITEMW_SIZE);
            item.set(ValueLayout.JAVA_INT, 0, LVIF_TEXT);       // mask
            item.set(ValueLayout.JAVA_INT, 4, itemIndex);       // iItem
            item.set(ValueLayout.JAVA_INT, 8, subItemIndex);    // iSubItem
            item.set(ValueLayout.ADDRESS, 24, textSeg);          // pszText
            SendMessage(hListView, LVM_SETITEMW, 0, item.address());
        }
    }

    /**
     * Delete all items from a ListView.
     */
    public static void ListView_DeleteAllItems(long hListView) {
        SendMessage(hListView, LVM_DELETEALLITEMS, 0, 0);
    }

    /**
     * Delete a single item from a ListView.
     */
    public static boolean ListView_DeleteItem(long hListView, int index) {
        return SendMessage(hListView, LVM_DELETEITEM, index, 0) != 0;
    }

    /**
     * Get the number of items in a ListView.
     */
    public static int ListView_GetItemCount(long hListView) {
        return (int) SendMessage(hListView, LVM_GETITEMCOUNT, 0, 0);
    }

    /**
     * Get the number of selected items in a ListView.
     */
    public static int ListView_GetSelectedCount(long hListView) {
        return (int) SendMessage(hListView, LVM_GETSELECTEDCOUNT, 0, 0);
    }

    /**
     * Get the index of the first selected item.
     *
     * @return Selected item index, or -1 if none
     */
    public static int ListView_GetSelectedIndex(long hListView) {
        return (int) SendMessage(hListView, LVM_GETNEXTITEM, -1, LVNI_SELECTED);
    }

    /**
     * Get a column's width.
     */
    public static int ListView_GetColumnWidth(long hListView, int columnIndex) {
        return (int) SendMessage(hListView, LVM_GETCOLUMNWIDTH, columnIndex, 0);
    }

    /**
     * Set a column's width.
     */
    public static void ListView_SetColumnWidth(long hListView, int columnIndex, int width) {
        SendMessage(hListView, LVM_SETCOLUMNWIDTH, columnIndex, width);
    }

    /**
     * Set ListView extended styles (e.g., full row select, grid lines).
     */
    public static void ListView_SetExtendedStyle(long hListView, int mask, int style) {
        SendMessage(hListView, LVM_SETEXTENDEDLISTVIEWSTYLE, mask, style);
    }

    // ── Popup Menu ──────────────────────────────────────────────

    /**
     * Create a menu bar.
     *
     * @return Menu handle
     */
    public static long CreateMenu() {
        try {
            return (long) createMenu.invokeExact();
        } catch (Throwable t) {
            throw new RuntimeException("CreateMenu failed", t);
        }
    }

    /**
     * Attach a menu bar to a window.
     */
    public static boolean SetMenu(long hWnd, long hMenu) {
        try {
            return (int) setMenu.invokeExact(hWnd, hMenu) != 0;
        } catch (Throwable t) {
            throw new RuntimeException("SetMenu failed", t);
        }
    }

    /**
     * Create a popup menu.
     *
     * @return Menu handle
     */
    public static long CreatePopupMenu() {
        try {
            return (long) createPopupMenu.invokeExact();
        } catch (Throwable t) {
            throw new RuntimeException("CreatePopupMenu failed", t);
        }
    }

    /**
     * Append a string item to a menu.
     */
    public static void AppendMenu(long hMenu, int id, String text) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment textSeg = allocateWideString(arena, text);
            int ignored = (int) appendMenuW.invokeExact(hMenu, MF_STRING, (long) id, textSeg);
        } catch (Throwable t) {
            throw new RuntimeException("AppendMenuW failed", t);
        }
    }

    /**
     * Append a submenu (popup menu) to a menu bar or parent menu.
     */
    public static void AppendSubmenu(long hMenu, long hSubmenu, String text) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment textSeg = allocateWideString(arena, text);
            int ignored = (int) appendMenuW.invokeExact(hMenu, MF_POPUP, hSubmenu, textSeg);
        } catch (Throwable t) {
            throw new RuntimeException("AppendMenuW(MF_POPUP) failed", t);
        }
    }

    /**
     * Append a separator to a menu.
     */
    public static void AppendMenuSeparator(long hMenu) {
        try {
            int ignored = (int) appendMenuW.invokeExact(hMenu, MF_SEPARATOR, 0L, MemorySegment.NULL);
        } catch (Throwable t) {
            throw new RuntimeException("AppendMenuW separator failed", t);
        }
    }

    /**
     * Show a popup menu at screen coordinates and return the selected item ID.
     *
     * @return Selected menu item ID, or 0 if cancelled
     */
    public static int TrackPopupMenu(long hMenu, long hWnd) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment pt = arena.allocate(8); // POINT: x(4) + y(4)
            int ignored = (int) getCursorPos.invokeExact(pt);
            int x = pt.get(ValueLayout.JAVA_INT, 0);
            int y = pt.get(ValueLayout.JAVA_INT, 4);
            return (int) trackPopupMenu.invokeExact(hMenu, TPM_RETURNCMD | TPM_NONOTIFY,
                    x, y, 0, hWnd, MemorySegment.NULL);
        } catch (Throwable t) {
            throw new RuntimeException("TrackPopupMenu failed", t);
        }
    }

    /**
     * Show a popup menu at explicit screen coordinates and return the selected item ID.
     *
     * @return Selected menu item ID, or 0 if cancelled
     */
    public static int TrackPopupMenuAt(long hMenu, long hWnd, int x, int y) {
        try {
            return (int) trackPopupMenu.invokeExact(hMenu, TPM_RETURNCMD | TPM_NONOTIFY,
                    x, y, 0, hWnd, MemorySegment.NULL);
        } catch (Throwable t) {
            throw new RuntimeException("TrackPopupMenu failed", t);
        }
    }

    /**
     * Destroy a menu.
     */
    public static void DestroyMenu(long hMenu) {
        try {
            int ignored = (int) destroyMenu.invokeExact(hMenu);
        } catch (Throwable t) {
            throw new RuntimeException("DestroyMenu failed", t);
        }
    }

    /**
     * Load the default application icon (IDI_APPLICATION).
     */
    public static long LoadDefaultIcon() {
        try {
            return (long) loadIconW.invokeExact(0L, 32512L); // IDI_APPLICATION = MAKEINTRESOURCE(32512)
        } catch (Throwable t) {
            throw new RuntimeException("LoadIconW failed", t);
        }
    }

    /**
     * Get a system metric value (screen width, height, etc.).
     */
    public static int GetSystemMetrics(int nIndex) {
        try {
            return (int) getSystemMetrics.invokeExact(nIndex);
        } catch (Throwable t) {
            throw new RuntimeException("GetSystemMetrics failed", t);
        }
    }

    /**
     * Compute the window size needed for a given client area size, style, and ex-style.
     * Returns int[4] = {left, top, right, bottom} of the window rect.
     */
    public static int[] AdjustWindowRectEx(int clientW, int clientH, int style, int exStyle) {
        try (Arena arena = Arena.ofConfined()) {
            // RECT: left, top, right, bottom (4 ints)
            MemorySegment rect = arena.allocate(16);
            rect.set(ValueLayout.JAVA_INT, 0, 0);            // left
            rect.set(ValueLayout.JAVA_INT, 4, 0);            // top
            rect.set(ValueLayout.JAVA_INT, 8, clientW);      // right
            rect.set(ValueLayout.JAVA_INT, 12, clientH);     // bottom
            int ignored = (int) adjustWindowRectEx.invokeExact(rect, style, 0, exStyle);
            return new int[]{
                    rect.get(ValueLayout.JAVA_INT, 0),
                    rect.get(ValueLayout.JAVA_INT, 4),
                    rect.get(ValueLayout.JAVA_INT, 8),
                    rect.get(ValueLayout.JAVA_INT, 12)
            };
        } catch (Throwable t) {
            throw new RuntimeException("AdjustWindowRectEx failed", t);
        }
    }

    // ── NMHDR reader ────────────────────────────────────────────

    /**
     * Read the notification code from an NMHDR pointer (lParam of WM_NOTIFY).
     */
    public static int NMHDR_GetCode(long lParam) {
        return MemorySegment.ofAddress(lParam).reinterpret(NMHDR_SIZE)
                .get(ValueLayout.JAVA_INT, NMHDR_CODE);
    }

    /**
     * Read hwndFrom from an NMHDR pointer.
     */
    public static long NMHDR_GetHwndFrom(long lParam) {
        return MemorySegment.ofAddress(lParam).reinterpret(NMHDR_SIZE)
                .get(ValueLayout.JAVA_LONG, NMHDR_HWND_FROM);
    }
}
