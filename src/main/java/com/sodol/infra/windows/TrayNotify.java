package com.sodol.infra.windows;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;

/**
 * FFM bindings for ITrayNotify COM interface (undocumented).
 * Allows controlling tray icon visibility preference (force visible).
 *
 * Sources:
 * - https://gist.github.com/ysc3839/25e8ed113c4e975b6781c9759ed4ee87
 * - https://alediaferia.com/2014/11/09/workaround-windows-tray-area-item-preference/
 * - https://www.geoffchappell.com/studies/windows/shell/explorer/interfaces/notifyitem.htm
 */
public final class TrayNotify {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Linker LINKER = Linker.nativeLinker();

    // Preference values for NOTIFYITEM.dwPreference
    public static final int PREFERENCE_SHOW_WHEN_ACTIVE = 0;  // Only show notifications
    public static final int PREFERENCE_SHOW_NEVER = 1;         // Hide icon and notifications
    public static final int PREFERENCE_SHOW_ALWAYS = 2;        // Force visible in tray

    // CLSID_TrayNotify: {25DEAD04-1EAC-4911-9E3A-AD0A4AB560FD}
    private static final int CLSID_TRAYNOTIFY_DATA1 = 0x25DEAD04;
    private static final short CLSID_TRAYNOTIFY_DATA2 = (short) 0x1EAC;
    private static final short CLSID_TRAYNOTIFY_DATA3 = (short) 0x4911;
    private static final byte[] CLSID_TRAYNOTIFY_DATA4 = {
        (byte) 0x9E, (byte) 0x3A, (byte) 0xAD, (byte) 0x0A,
        (byte) 0x4A, (byte) 0xB5, (byte) 0x60, (byte) 0xFD
    };

    // IID_ITrayNotify (Windows 7): {FB852B2C-6BAD-4605-9551-F15F87830935}
    private static final int IID_TRAYNOTIFY_WIN7_DATA1 = 0xFB852B2C;
    private static final short IID_TRAYNOTIFY_WIN7_DATA2 = (short) 0x6BAD;
    private static final short IID_TRAYNOTIFY_WIN7_DATA3 = (short) 0x4605;
    private static final byte[] IID_TRAYNOTIFY_WIN7_DATA4 = {
        (byte) 0x95, (byte) 0x51, (byte) 0xF1, (byte) 0x5F,
        (byte) 0x87, (byte) 0x83, (byte) 0x09, (byte) 0x35
    };

    // IID_ITrayNotifyWin8: {D133CE13-3537-48BA-93A7-AFCD5D2053B4}
    private static final int IID_TRAYNOTIFY_WIN8_DATA1 = 0xD133CE13;
    private static final short IID_TRAYNOTIFY_WIN8_DATA2 = (short) 0x3537;
    private static final short IID_TRAYNOTIFY_WIN8_DATA3 = (short) 0x48BA;
    private static final byte[] IID_TRAYNOTIFY_WIN8_DATA4 = {
        (byte) 0x93, (byte) 0xA7, (byte) 0xAF, (byte) 0xCD,
        (byte) 0x5D, (byte) 0x20, (byte) 0x53, (byte) 0xB4
    };

    // GUID layout: Data1(4) + Data2(2) + Data3(2) + Data4(8) = 16 bytes
    private static final StructLayout GUID_LAYOUT = MemoryLayout.structLayout(
        ValueLayout.JAVA_INT.withName("Data1"),
        ValueLayout.JAVA_SHORT.withName("Data2"),
        ValueLayout.JAVA_SHORT.withName("Data3"),
        MemoryLayout.sequenceLayout(8, ValueLayout.JAVA_BYTE).withName("Data4")
    );

    // NOTIFYITEM layout (x64): 56 bytes total
    // pszExeName(8) + pszTip(8) + hIcon(8) + hWnd(8) + dwPreference(4) + uID(4) + guidItem(16)
    private static final StructLayout NOTIFYITEM_LAYOUT = MemoryLayout.structLayout(
        ValueLayout.ADDRESS.withName("pszExeName"),      // offset 0: PWSTR
        ValueLayout.ADDRESS.withName("pszTip"),          // offset 8: PWSTR
        ValueLayout.JAVA_LONG.withName("hIcon"),         // offset 16: HICON (handle, not pointer)
        ValueLayout.JAVA_LONG.withName("hWnd"),          // offset 24: HWND (handle, not pointer)
        ValueLayout.JAVA_INT.withName("dwPreference"),   // offset 32: DWORD
        ValueLayout.JAVA_INT.withName("uID"),            // offset 36: UINT
        GUID_LAYOUT.withName("guidItem")                 // offset 40: GUID (16 bytes)
    );

    // SetPreference method descriptor: HRESULT SetPreference(this, NOTIFYITEM*)
    private static final FunctionDescriptor SETPREFERENCE_DESC = FunctionDescriptor.of(
        ValueLayout.JAVA_INT,    // HRESULT return
        ValueLayout.ADDRESS,     // this (ITrayNotify*)
        ValueLayout.ADDRESS      // const NOTIFYITEM*
    );

    // Release method descriptor: ULONG Release(this)
    private static final FunctionDescriptor RELEASE_DESC = FunctionDescriptor.of(
        ValueLayout.JAVA_INT,    // ULONG return
        ValueLayout.ADDRESS      // this
    );

    // CoCreateInstance
    private static final MethodHandle coCreateInstance;

    // Vtable indices for SetPreference (differ between Win7 and Win8+)
    private static final int SETPREFERENCE_VTABLE_WIN7 = 4;
    private static final int SETPREFERENCE_VTABLE_WIN8 = 5;

    // Detect Windows version once
    private static final boolean IS_WIN8_OR_LATER;

    static {
        SymbolLookup ole32 = SymbolLookup.libraryLookup("ole32", Arena.global());

        // HRESULT CoCreateInstance(REFCLSID rclsid, LPUNKNOWN pUnkOuter, DWORD dwClsContext, REFIID riid, LPVOID* ppv)
        coCreateInstance = LINKER.downcallHandle(
            ole32.find("CoCreateInstance").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // HRESULT
                ValueLayout.ADDRESS,     // REFCLSID
                ValueLayout.ADDRESS,     // pUnkOuter (NULL)
                ValueLayout.JAVA_INT,    // dwClsContext
                ValueLayout.ADDRESS,     // REFIID
                ValueLayout.ADDRESS      // ppv
            )
        );

        // Detect Windows 8 or later
        String osVersion = System.getProperty("os.version", "");
        IS_WIN8_OR_LATER = isWindows8OrLater(osVersion);
        log.debug("Windows version detection: os.version={}, isWin8OrLater={}", osVersion, IS_WIN8_OR_LATER);
    }

    private TrayNotify() {}

    /**
     * Set the visibility preference for a tray icon.
     *
     * @param hWnd       The message window handle (from TrayItem/Display)
     * @param uID        The tray icon ID
     * @param preference One of PREFERENCE_SHOW_WHEN_ACTIVE, PREFERENCE_SHOW_NEVER, PREFERENCE_SHOW_ALWAYS
     * @return true if successful, false on error
     */
    public static boolean setPreference(long hWnd, int uID, int preference) {
        log.debug("setPreference(hWnd={}, uID={}, preference={})", hWnd, uID, preference);

        try (Arena arena = Arena.ofConfined()) {
            // Allocate CLSID_TrayNotify
            MemorySegment clsid = allocateGuid(arena,
                CLSID_TRAYNOTIFY_DATA1, CLSID_TRAYNOTIFY_DATA2,
                CLSID_TRAYNOTIFY_DATA3, CLSID_TRAYNOTIFY_DATA4);

            // Allocate IID (Win7 or Win8+ version)
            MemorySegment iid;
            int setPreferenceIndex;
            if (IS_WIN8_OR_LATER) {
                iid = allocateGuid(arena,
                    IID_TRAYNOTIFY_WIN8_DATA1, IID_TRAYNOTIFY_WIN8_DATA2,
                    IID_TRAYNOTIFY_WIN8_DATA3, IID_TRAYNOTIFY_WIN8_DATA4);
                setPreferenceIndex = SETPREFERENCE_VTABLE_WIN8;
            } else {
                iid = allocateGuid(arena,
                    IID_TRAYNOTIFY_WIN7_DATA1, IID_TRAYNOTIFY_WIN7_DATA2,
                    IID_TRAYNOTIFY_WIN7_DATA3, IID_TRAYNOTIFY_WIN7_DATA4);
                setPreferenceIndex = SETPREFERENCE_VTABLE_WIN7;
            }

            // Allocate pointer to receive ITrayNotify*
            MemorySegment ppv = arena.allocate(ValueLayout.ADDRESS);

            // CoCreateInstance(CLSID_TrayNotify, NULL, CLSCTX_LOCAL_SERVER, IID_ITrayNotify, &pTrayNotify)
            int CLSCTX_LOCAL_SERVER = 4;
            int hr = (int) coCreateInstance.invokeExact(clsid, MemorySegment.NULL, CLSCTX_LOCAL_SERVER, iid, ppv);
            if (hr < 0) {
                log.error("CoCreateInstance failed: HRESULT={}", String.format("0x%08X", hr));
                return false;
            }

            MemorySegment pTrayNotify = ppv.get(ValueLayout.ADDRESS, 0);
            if (pTrayNotify.address() == 0) {
                log.error("CoCreateInstance returned null pointer");
                return false;
            }
            pTrayNotify = pTrayNotify.reinterpret(8);  // Need vtable pointer

            try {
                // Get executable path
                String exePath = getExecutablePath();
                MemorySegment exePathStr = allocateWideString(arena, exePath);

                // Allocate NOTIFYITEM
                MemorySegment notifyItem = arena.allocate(NOTIFYITEM_LAYOUT);
                notifyItem.set(ValueLayout.ADDRESS, 0, exePathStr);           // pszExeName
                notifyItem.set(ValueLayout.ADDRESS, 8, MemorySegment.NULL);   // pszTip (not needed)
                notifyItem.set(ValueLayout.JAVA_LONG, 16, 0L);                // hIcon (not needed)
                notifyItem.set(ValueLayout.JAVA_LONG, 24, hWnd);              // hWnd
                notifyItem.set(ValueLayout.JAVA_INT, 32, preference);         // dwPreference
                notifyItem.set(ValueLayout.JAVA_INT, 36, uID);                // uID
                // guidItem at offset 40 - leave as zeros (GUID_NULL)

                // Get vtable and call SetPreference
                MemorySegment vtable = pTrayNotify.get(ValueLayout.ADDRESS, 0)
                    .reinterpret(8 * 8);  // 8 methods max
                MemorySegment setPreferencePtr = vtable.get(ValueLayout.ADDRESS, setPreferenceIndex * 8L);
                MethodHandle setPreference = LINKER.downcallHandle(setPreferencePtr, SETPREFERENCE_DESC);

                hr = (int) setPreference.invokeExact(pTrayNotify, notifyItem);
                if (hr < 0) {
                    log.error("SetPreference failed: HRESULT={}", String.format("0x%08X", hr));
                    return false;
                }

                log.debug("SetPreference succeeded");
                return true;

            } finally {
                // Release ITrayNotify
                MemorySegment vtable = pTrayNotify.get(ValueLayout.ADDRESS, 0)
                    .reinterpret(8 * 8);
                MemorySegment releasePtr = vtable.get(ValueLayout.ADDRESS, 2 * 8L);  // Release at index 2
                MethodHandle release = LINKER.downcallHandle(releasePtr, RELEASE_DESC);
                int ignored = (int) release.invokeExact(pTrayNotify);
            }

        } catch (Throwable t) {
            log.error("setPreference failed with exception", t);
            return false;
        }
    }

    /**
     * Force a tray icon to be always visible in the notification area.
     * Uses registry approach for Windows 10/11 compatibility.
     */
    public static boolean forceVisible(long hWnd, int uID) {
        // Try registry approach (works on Windows 10/11)
        if (setIsPromotedViaRegistry(uID, true)) {
            log.debug("forceVisible succeeded via registry");
            return true;
        }
        // ITrayNotify is broken on Windows 10 Fall Creators Update and later - don't use it
        if (!IS_WIN8_OR_LATER) {
            return setPreference(hWnd, uID, PREFERENCE_SHOW_ALWAYS);
        }
        log.warn("forceVisible failed - registry approach didn't find matching icon");
        return false;
    }

    /**
     * Reset tray icon to default visibility (show when active).
     */
    public static boolean resetVisibility(long hWnd, int uID) {
        // Try registry approach
        if (setIsPromotedViaRegistry(uID, false)) {
            log.debug("resetVisibility succeeded via registry");
            return true;
        }
        // ITrayNotify is broken on Windows 10+
        if (!IS_WIN8_OR_LATER) {
            return setPreference(hWnd, uID, PREFERENCE_SHOW_WHEN_ACTIVE);
        }
        log.warn("resetVisibility failed - registry approach didn't find matching icon");
        return false;
    }

    /**
     * Set IsPromoted value in NotifyIconSettings registry.
     * This is the Windows 10/11 approach to force tray icon visibility.
     *
     * Matches by BOTH ExecutablePath AND UID to handle multiple instances
     * of the same exe or multiple tray icons from one process.
     *
     * @param uID      the tray icon ID to match
     * @param promoted true to always show, false to use default behavior
     * @return true if successful, false on any error (NEVER crashes)
     */
    private static boolean setIsPromotedViaRegistry(int uID, boolean promoted) {
        try {
            // Step 1: Get our exe path from ProcessHandle
            String ourExePath = ProcessHandle.current().info().command().orElse("");
            if (ourExePath.isEmpty()) {
                log.debug("Could not get exe path from ProcessHandle");
                return false;
            }
            log.trace("Our exe path: {}, looking for UID: {}", ourExePath, uID);

            // Step 2: Open registry
            String basePath = "Control Panel\\NotifyIconSettings";
            long baseKey = Advapi32.RegOpenKey(Advapi32.HKEY_CURRENT_USER, basePath, Advapi32.KEY_READ);
            if (baseKey == 0) {
                log.debug("Failed to open NotifyIconSettings registry key");
                return false;
            }

            try {
                // Step 3: Enumerate all subkeys
                for (int i = 0; ; i++) {
                    String subKeyName = Advapi32.RegEnumKey(baseKey, i);
                    if (subKeyName == null) {
                        break;  // No more keys
                    }

                    // Step 4: Open subkey and read ExecutablePath + UID
                    long subKey = Advapi32.RegOpenKey(baseKey, subKeyName, Advapi32.KEY_READ);
                    if (subKey == 0) continue;

                    try {
                        String regExePath = Advapi32.RegQueryString(subKey, "ExecutablePath");
                        if (regExePath == null) continue;

                        int regUID = Advapi32.RegQueryDword(subKey, "UID");

                        log.trace("Registry entry: {} -> path={}, UID={}", subKeyName, regExePath, regUID);

                        // Step 5: Compare BOTH full path (case-insensitive) AND UID
                        if (regExePath.equalsIgnoreCase(ourExePath) && regUID == uID) {
                            log.debug("Found exact match: {} (path + UID={})", subKeyName, uID);

                            // Close and reopen with write access
                            Advapi32.RegCloseKey(subKey);
                            subKey = Advapi32.RegOpenKey(baseKey, subKeyName,
                                Advapi32.KEY_READ | Advapi32.KEY_WRITE);

                            if (subKey == 0) {
                                log.warn("Failed to open registry key for writing: {}", subKeyName);
                                return false;
                            }

                            // Set IsPromoted
                            boolean success = Advapi32.RegSetDword(subKey, "IsPromoted", promoted ? 1 : 0);
                            log.info("Set IsPromoted={} for {}: {}", promoted ? 1 : 0, subKeyName,
                                success ? "success" : "failed");
                            return success;
                        }
                    } finally {
                        if (subKey != 0) Advapi32.RegCloseKey(subKey);
                    }
                }

                log.debug("No matching tray icon found in registry for: {} with UID={}", ourExePath, uID);
                return false;

            } finally {
                Advapi32.RegCloseKey(baseKey);
            }

        } catch (Throwable t) {
            // NEVER crash - log and return false
            log.warn("setIsPromotedViaRegistry failed: {}", t.getMessage());
            return false;
        }
    }

    private static MemorySegment allocateGuid(Arena arena, int data1, short data2, short data3, byte[] data4) {
        MemorySegment guid = arena.allocate(GUID_LAYOUT);
        guid.set(ValueLayout.JAVA_INT, 0, data1);
        guid.set(ValueLayout.JAVA_SHORT, 4, data2);
        guid.set(ValueLayout.JAVA_SHORT, 6, data3);
        for (int i = 0; i < 8; i++) {
            guid.set(ValueLayout.JAVA_BYTE, 8 + i, data4[i]);
        }
        return guid;
    }

    private static MemorySegment allocateWideString(Arena arena, String str) {
        byte[] bytes = str.getBytes(StandardCharsets.UTF_16LE);
        MemorySegment seg = arena.allocate(bytes.length + 2);  // +2 for null terminator
        seg.copyFrom(MemorySegment.ofArray(bytes));
        return seg;
    }

    private static String getExecutablePath() {
        // Get full path first
        String fullPath = null;

        // Method 1: ProcessHandle (most reliable for current process)
        try {
            var command = ProcessHandle.current().info().command();
            if (command.isPresent()) {
                fullPath = command.get();
            }
        } catch (Exception e) {
            log.trace("ProcessHandle.command() failed: {}", e.getMessage());
        }

        // Method 2: Fallback to java.exe
        if (fullPath == null) {
            String javaHome = System.getProperty("java.home");
            fullPath = javaHome + "\\bin\\java.exe";
        }

        log.trace("Executable full path: {}", fullPath);
        return fullPath;
    }

    private static boolean isWindows8OrLater(String osVersion) {
        // os.version returns "10.0" for Windows 10/11, "6.3" for Windows 8.1, "6.2" for Windows 8
        // Windows 7 is "6.1"
        try {
            if (osVersion.isEmpty()) return true;  // Default to Win8+ behavior
            String[] parts = osVersion.split("\\.");
            int major = Integer.parseInt(parts[0]);
            int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            // 6.2 = Win8, 6.3 = Win8.1, 10.0 = Win10/11
            return major > 6 || (major == 6 && minor >= 2);
        } catch (NumberFormatException e) {
            return true;  // Default to Win8+ behavior
        }
    }
}
