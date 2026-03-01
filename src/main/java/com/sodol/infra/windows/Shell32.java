package com.sodol.infra.windows;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * FFM bindings to Windows shell32.dll.
 * Requires Java 22+ (FFM API is stable).
 *
 * Provides:
 * - SHFileOperation for fast recursive directory deletion
 * - SHGetPropertyStoreForWindow for reading window properties (AppUserModelID)
 */
public final class Shell32 {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup SHELL32;

    // IID_IPropertyStore: {886D8EEB-8CF2-4446-8D02-CDBA1DBDCF99}
    private static final int IID_PROPERTYSTORE_DATA1 = 0x886D8EEB;
    private static final short IID_PROPERTYSTORE_DATA2 = (short) 0x8CF2;
    private static final short IID_PROPERTYSTORE_DATA3 = (short) 0x4446;
    private static final byte[] IID_PROPERTYSTORE_DATA4 = {
        (byte) 0x8D, (byte) 0x02, (byte) 0xCD, (byte) 0xBA,
        (byte) 0x1D, (byte) 0xBD, (byte) 0xCF, (byte) 0x99
    };

    // PKEY_AppUserModel_ID: {9F4C2855-9F79-4B39-A8D0-E1D42DE1D5F3}, pid=5
    private static final int PKEY_APPUSERMODEL_DATA1 = 0x9F4C2855;
    private static final short PKEY_APPUSERMODEL_DATA2 = (short) 0x9F79;
    private static final short PKEY_APPUSERMODEL_DATA3 = (short) 0x4B39;
    private static final byte[] PKEY_APPUSERMODEL_DATA4 = {
        (byte) 0xA8, (byte) 0xD0, (byte) 0xE1, (byte) 0xD4,
        (byte) 0x2D, (byte) 0xE1, (byte) 0xD5, (byte) 0xF3
    };
    private static final int PKEY_APPUSERMODEL_PID = 5;

    // VARTYPE for PROPVARIANT
    private static final short VT_EMPTY = 0;
    private static final short VT_LPWSTR = 31;

    // GUID layout: Data1(4) + Data2(2) + Data3(2) + Data4(8) = 16 bytes
    private static final StructLayout GUID_LAYOUT = MemoryLayout.structLayout(
        ValueLayout.JAVA_INT.withName("Data1"),
        ValueLayout.JAVA_SHORT.withName("Data2"),
        ValueLayout.JAVA_SHORT.withName("Data3"),
        MemoryLayout.sequenceLayout(8, ValueLayout.JAVA_BYTE).withName("Data4")
    );

    // PROPERTYKEY layout: GUID(16) + pid(4) = 20 bytes
    private static final StructLayout PROPERTYKEY_LAYOUT = MemoryLayout.structLayout(
        GUID_LAYOUT.withName("fmtid"),
        ValueLayout.JAVA_INT.withName("pid")
    );

    // PROPVARIANT layout (simplified for VT_LPWSTR): vt(2) + reserved(6) + pwszVal(8) = 16 bytes
    private static final StructLayout PROPVARIANT_LAYOUT = MemoryLayout.structLayout(
        ValueLayout.JAVA_SHORT.withName("vt"),
        ValueLayout.JAVA_SHORT.withName("wReserved1"),
        ValueLayout.JAVA_SHORT.withName("wReserved2"),
        ValueLayout.JAVA_SHORT.withName("wReserved3"),
        ValueLayout.ADDRESS.withName("pwszVal")
    );

    // File operation types
    public static final int FO_MOVE = 0x0001;
    public static final int FO_COPY = 0x0002;
    public static final int FO_DELETE = 0x0003;
    public static final int FO_RENAME = 0x0004;

    // File operation flags
    public static final int FOF_SILENT = 0x0004;           // Don't display progress dialog
    public static final int FOF_NOCONFIRMATION = 0x0010;   // Don't ask for confirmation
    public static final int FOF_NOERRORUI = 0x0400;        // Don't display error UI
    public static final int FOF_NOCONFIRMMKDIR = 0x0200;   // Don't confirm creating new dirs

    // SHFILEOPSTRUCTW layout (x64):
    // hwnd(8) + wFunc(4) + pad(4) + pFrom(8) + pTo(8) + fFlags(2) + pad(2) +
    // fAnyOperationsAborted(4) + hNameMappings(8) + lpszProgressTitle(8) = 56 bytes
    // Note: offset 40 is already 8-byte aligned, no padding needed before hNameMappings
    public static final StructLayout SHFILEOPSTRUCTW = MemoryLayout.structLayout(
        ValueLayout.ADDRESS.withName("hwnd"),                    // offset 0, 8 bytes
        ValueLayout.JAVA_INT.withName("wFunc"),                  // offset 8, 4 bytes
        MemoryLayout.paddingLayout(4),                           // offset 12, 4 bytes (align pFrom to 8)
        ValueLayout.ADDRESS.withName("pFrom"),                   // offset 16, 8 bytes
        ValueLayout.ADDRESS.withName("pTo"),                     // offset 24, 8 bytes
        ValueLayout.JAVA_SHORT.withName("fFlags"),               // offset 32, 2 bytes
        MemoryLayout.paddingLayout(2),                           // offset 34, 2 bytes
        ValueLayout.JAVA_INT.withName("fAnyOperationsAborted"),  // offset 36, 4 bytes
        ValueLayout.ADDRESS.withName("hNameMappings"),           // offset 40, 8 bytes (40 is 8-aligned)
        ValueLayout.ADDRESS.withName("lpszProgressTitle")        // offset 48, 8 bytes
    );  // Total: 56 bytes

    // Offsets for direct field access
    private static final long OFFSET_HWND = 0;
    private static final long OFFSET_WFUNC = 8;
    private static final long OFFSET_PFROM = 16;
    private static final long OFFSET_PTO = 24;
    private static final long OFFSET_FFLAGS = 32;

    // Shell_NotifyIcon constants
    public static final int NIM_ADD = 0x00000000;
    public static final int NIM_MODIFY = 0x00000001;
    public static final int NIM_DELETE = 0x00000002;
    public static final int NIM_SETVERSION = 0x00000004;

    public static final int NIF_MESSAGE = 0x00000001;
    public static final int NIF_ICON = 0x00000002;
    public static final int NIF_TIP = 0x00000004;
    public static final int NIF_INFO = 0x00000010;

    // NOTIFYICONDATAW struct size (V2 — supports szTip[128] and balloon fields)
    // cbSize(4) + pad(4) + hWnd(8) + uID(4) + uFlags(4) + uCallbackMessage(4) + pad(4) + hIcon(8) +
    // szTip[128](256) + dwState(4) + dwStateMask(4) + szInfo[256](512) + uVersion/uTimeout(4) + pad(4) +
    // szInfoTitle[64](128) + dwInfoFlags(4) + pad(4) = 956
    // Actually, let's use the exact NOTIFYICONDATAW_V2 size from Windows headers: 936 bytes
    // (slightly different packing). Let's use the struct carefully:
    // Offset 0: cbSize (DWORD, 4)
    // Offset 4: pad (4) — align hWnd to 8
    // Offset 8: hWnd (HWND, 8)
    // Offset 16: uID (UINT, 4)
    // Offset 20: uFlags (UINT, 4)
    // Offset 24: uCallbackMessage (UINT, 4)
    // Offset 28: pad (4) — align hIcon to 8
    // Offset 32: hIcon (HICON, 8)
    // Offset 40: szTip[128] (128 WCHAR = 256 bytes)
    // Offset 296: dwState (DWORD, 4)
    // Offset 300: dwStateMask (DWORD, 4)
    // Offset 304: szInfo[256] (256 WCHAR = 512 bytes)
    // Offset 816: uVersion/uTimeout (UINT, 4)
    // Offset 820: pad (4)
    // Offset 824: szInfoTitle[64] (64 WCHAR = 128 bytes)
    // Offset 952: dwInfoFlags (DWORD, 4)
    // Offset 956: pad to next 8 = 960
    // We'll use 960 to be safe.
    public static final int NOTIFYICONDATAW_SIZE = 960;
    public static final int NID_OFFSET_CBSIZE = 0;
    public static final int NID_OFFSET_HWND = 8;
    public static final int NID_OFFSET_UID = 16;
    public static final int NID_OFFSET_UFLAGS = 20;
    public static final int NID_OFFSET_UCALLBACKMESSAGE = 24;
    public static final int NID_OFFSET_HICON = 32;
    public static final int NID_OFFSET_SZTIP = 40;

    private static final MethodHandle shFileOperationW;
    private static final MethodHandle shGetPropertyStoreForWindow;
    private static final MethodHandle coTaskMemAlloc;
    private static final MethodHandle shellNotifyIconW;

    // IPropertyStore vtable method descriptors
    // vtable layout: QueryInterface(0), AddRef(1), Release(2), GetCount(3), GetAt(4), GetValue(5), SetValue(6), Commit(7)
    private static final FunctionDescriptor IPROPERTYSTORE_GETVALUE_DESC = FunctionDescriptor.of(
        ValueLayout.JAVA_INT,    // HRESULT return
        ValueLayout.ADDRESS,     // this (IPropertyStore*)
        ValueLayout.ADDRESS,     // REFPROPERTYKEY key
        ValueLayout.ADDRESS      // PROPVARIANT* pv
    );
    private static final FunctionDescriptor IPROPERTYSTORE_SETVALUE_DESC = FunctionDescriptor.of(
        ValueLayout.JAVA_INT,    // HRESULT return
        ValueLayout.ADDRESS,     // this (IPropertyStore*)
        ValueLayout.ADDRESS,     // REFPROPERTYKEY key
        ValueLayout.ADDRESS      // const PROPVARIANT* propvar
    );
    private static final FunctionDescriptor IPROPERTYSTORE_COMMIT_DESC = FunctionDescriptor.of(
        ValueLayout.JAVA_INT,    // HRESULT return
        ValueLayout.ADDRESS      // this (IPropertyStore*)
    );
    private static final FunctionDescriptor IPROPERTYSTORE_RELEASE_DESC = FunctionDescriptor.of(
        ValueLayout.JAVA_INT,    // ULONG return
        ValueLayout.ADDRESS      // this (IPropertyStore*)
    );

    static {
        SHELL32 = SymbolLookup.libraryLookup("shell32", Arena.global());

        // int SHFileOperationW(LPSHFILEOPSTRUCTW lpFileOp)
        shFileOperationW = LINKER.downcallHandle(
            SHELL32.find("SHFileOperationW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // int return
                ValueLayout.ADDRESS     // LPSHFILEOPSTRUCTW
            )
        );

        // HRESULT SHGetPropertyStoreForWindow(HWND hwnd, REFIID riid, void** ppv)
        shGetPropertyStoreForWindow = LINKER.downcallHandle(
            SHELL32.find("SHGetPropertyStoreForWindow").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // HRESULT return
                ValueLayout.ADDRESS,    // HWND hwnd
                ValueLayout.ADDRESS,    // REFIID riid
                ValueLayout.ADDRESS     // void** ppv
            )
        );

        // LPVOID CoTaskMemAlloc(SIZE_T cb) - from ole32.dll
        SymbolLookup ole32 = SymbolLookup.libraryLookup("ole32", Arena.global());
        coTaskMemAlloc = LINKER.downcallHandle(
            ole32.find("CoTaskMemAlloc").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.ADDRESS,    // LPVOID return
                ValueLayout.JAVA_LONG   // SIZE_T cb
            )
        );

        // BOOL Shell_NotifyIconW(DWORD dwMessage, PNOTIFYICONDATAW lpData)
        shellNotifyIconW = LINKER.downcallHandle(
            SHELL32.find("Shell_NotifyIconW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,   // BOOL return
                ValueLayout.JAVA_INT,   // dwMessage (NIM_ADD, NIM_MODIFY, NIM_DELETE)
                ValueLayout.ADDRESS     // lpData (NOTIFYICONDATAW*)
            )
        );
    }

    private Shell32() {}

    /**
     * Delete a file or directory recursively using Windows Shell API.
     * Much faster than Java file-by-file deletion for directories.
     *
     * @param path File or directory to delete
     * @return 0 on success, error code on failure
     */
    public static int DeleteDirectory(Path path) {
        try (Arena arena = Arena.ofConfined()) {
            // pFrom must be double-null terminated (each path null-terminated, extra null at end)
            String pathStr = path.toAbsolutePath().toString();
            byte[] pathBytes = pathStr.getBytes(StandardCharsets.UTF_16LE);
            MemorySegment pFrom = arena.allocate(pathBytes.length + 4); // +4 for double null (2 wide chars)
            pFrom.copyFrom(MemorySegment.ofArray(pathBytes));
            // Rest is zero-initialized by allocate()

            // Allocate and populate SHFILEOPSTRUCTW
            MemorySegment fileOp = arena.allocate(SHFILEOPSTRUCTW);
            fileOp.set(ValueLayout.ADDRESS, OFFSET_HWND, MemorySegment.NULL);
            fileOp.set(ValueLayout.JAVA_INT, OFFSET_WFUNC, FO_DELETE);
            fileOp.set(ValueLayout.ADDRESS, OFFSET_PFROM, pFrom);
            fileOp.set(ValueLayout.ADDRESS, OFFSET_PTO, MemorySegment.NULL);
            fileOp.set(ValueLayout.JAVA_SHORT, OFFSET_FFLAGS,
                (short)(FOF_NOCONFIRMATION | FOF_NOERRORUI | FOF_SILENT));

            return (int) shFileOperationW.invokeExact(fileOp);
        } catch (Throwable t) {
            throw new RuntimeException("SHFileOperationW failed", t);
        }
    }

    /**
     * Get the AppUserModelID for a window.
     * Uses SHGetPropertyStoreForWindow + IPropertyStore COM interface.
     *
     * @param hwnd Window handle
     * @return AppUserModelID string, or null if not set or on error
     */
    public static String GetWindowAppUserModelID(MemorySegment hwnd) {
        if (hwnd == null || hwnd.address() == 0) {
            return null;
        }

        try (Arena arena = Arena.ofConfined()) {
            // Allocate IID_IPropertyStore GUID
            MemorySegment iid = arena.allocate(GUID_LAYOUT);
            iid.set(ValueLayout.JAVA_INT, 0, IID_PROPERTYSTORE_DATA1);
            iid.set(ValueLayout.JAVA_SHORT, 4, IID_PROPERTYSTORE_DATA2);
            iid.set(ValueLayout.JAVA_SHORT, 6, IID_PROPERTYSTORE_DATA3);
            for (int i = 0; i < 8; i++) {
                iid.set(ValueLayout.JAVA_BYTE, 8 + i, IID_PROPERTYSTORE_DATA4[i]);
            }

            // Allocate pointer to receive IPropertyStore*
            MemorySegment ppv = arena.allocate(ValueLayout.ADDRESS);

            // Call SHGetPropertyStoreForWindow
            int hr = (int) shGetPropertyStoreForWindow.invokeExact(hwnd, iid, ppv);
            if (hr < 0) {
                return null;  // Failed (HRESULT is negative for errors)
            }

            MemorySegment pPropertyStore = ppv.get(ValueLayout.ADDRESS, 0);
            if (pPropertyStore.address() == 0) {
                return null;
            }
            // Reinterpret to give segment a size (COM object, need at least vtable pointer)
            pPropertyStore = pPropertyStore.reinterpret(8);

            try {
                // Allocate PROPERTYKEY for PKEY_AppUserModel_ID
                MemorySegment pkey = arena.allocate(PROPERTYKEY_LAYOUT);
                pkey.set(ValueLayout.JAVA_INT, 0, PKEY_APPUSERMODEL_DATA1);
                pkey.set(ValueLayout.JAVA_SHORT, 4, PKEY_APPUSERMODEL_DATA2);
                pkey.set(ValueLayout.JAVA_SHORT, 6, PKEY_APPUSERMODEL_DATA3);
                for (int i = 0; i < 8; i++) {
                    pkey.set(ValueLayout.JAVA_BYTE, 8 + i, PKEY_APPUSERMODEL_DATA4[i]);
                }
                pkey.set(ValueLayout.JAVA_INT, 16, PKEY_APPUSERMODEL_PID);

                // Allocate PROPVARIANT
                MemorySegment propVar = arena.allocate(PROPVARIANT_LAYOUT);

                // Get vtable pointer (first field of COM object is vtable pointer)
                MemorySegment vtable = pPropertyStore.get(ValueLayout.ADDRESS, 0)
                        .reinterpret(8 * 8);  // 8 methods * 8 bytes per pointer

                // GetValue is at index 5 in vtable
                MemorySegment getValuePtr = vtable.get(ValueLayout.ADDRESS, 5 * 8);

                // Create downcall handle for GetValue
                MethodHandle getValue = LINKER.downcallHandle(getValuePtr, IPROPERTYSTORE_GETVALUE_DESC);

                // Call IPropertyStore::GetValue
                hr = (int) getValue.invokeExact(pPropertyStore, pkey, propVar);
                if (hr < 0) {
                    return null;
                }

                // Check VARTYPE
                short vt = propVar.get(ValueLayout.JAVA_SHORT, 0);
                if (vt != VT_LPWSTR) {
                    return null;  // Not a string
                }

                // Get string pointer
                MemorySegment pwszVal = propVar.get(ValueLayout.ADDRESS, 8);
                if (pwszVal.address() == 0) {
                    return null;
                }

                // Read the wide string (find null terminator)
                pwszVal = pwszVal.reinterpret(512 * 2);  // Max 512 chars
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 512; i++) {
                    char c = (char) pwszVal.get(ValueLayout.JAVA_SHORT, i * 2L);
                    if (c == 0) break;
                    sb.append(c);
                }

                return sb.toString();

            } finally {
                // Release IPropertyStore
                MemorySegment vtable = pPropertyStore.get(ValueLayout.ADDRESS, 0)
                        .reinterpret(8 * 8);
                MemorySegment releasePtr = vtable.get(ValueLayout.ADDRESS, 2 * 8);  // Release is at index 2
                MethodHandle release = LINKER.downcallHandle(releasePtr, IPROPERTYSTORE_RELEASE_DESC);
                int ignored = (int) release.invokeExact(pPropertyStore);
            }

        } catch (Throwable t) {
            // Silently fail - window may not have AppUserModelID
            return null;
        }
    }

    // HRESULT codes for SetWindowAppUserModelID
    public static final int S_OK = 0;
    public static final int E_INVALIDARG = 0x80070057;
    public static final int E_FAIL = 0x80004005;

    // Custom error codes (positive values to distinguish from HRESULT)
    public static final int ERR_NULL_HWND = 1;
    public static final int ERR_NULL_APPID = 2;
    public static final int ERR_NULL_PROPERTYSTORE = 3;
    public static final int ERR_EXCEPTION = 4;

    /**
     * Set the AppUserModelID on a window's property store.
     * This is required for FindWindowByAppUserModelID to work, because
     * SetCurrentProcessExplicitAppUserModelID (called by SWT's Display.setAppName)
     * only sets the process-level ID, not the window-level property.
     *
     * @param hwnd Window handle
     * @param appUserModelID The AppUserModelID to set
     * @return S_OK (0) on success, negative HRESULT on COM failure, positive code on other errors
     */
    // ── Tray Icon (Shell_NotifyIcon) ────────────────────────────

    /**
     * Add a tray icon.
     * @param hWnd           Window to receive callback messages
     * @param iconId         Unique ID for this icon (within the window)
     * @param callbackMsg    Custom message ID sent to hWnd on tray events (e.g., WM_APP+1)
     * @param hIcon          Icon handle
     * @param tooltip        Tooltip text (max 127 chars)
     * @param arena          Arena for the NOTIFYICONDATAW struct (must outlive the icon)
     * @return The allocated NOTIFYICONDATAW segment (needed for modify/delete), or null on failure
     */
    public static MemorySegment TrayIcon_Add(long hWnd, int iconId, int callbackMsg,
                                              long hIcon, String tooltip, Arena arena) {
        MemorySegment nid = arena.allocate(NOTIFYICONDATAW_SIZE);
        nid.set(ValueLayout.JAVA_INT, NID_OFFSET_CBSIZE, NOTIFYICONDATAW_SIZE);
        nid.set(ValueLayout.JAVA_LONG, NID_OFFSET_HWND, hWnd);
        nid.set(ValueLayout.JAVA_INT, NID_OFFSET_UID, iconId);
        nid.set(ValueLayout.JAVA_INT, NID_OFFSET_UFLAGS, NIF_MESSAGE | NIF_ICON | NIF_TIP);
        nid.set(ValueLayout.JAVA_INT, NID_OFFSET_UCALLBACKMESSAGE, callbackMsg);
        nid.set(ValueLayout.JAVA_LONG, NID_OFFSET_HICON, hIcon);

        // Write tooltip (max 127 chars + null)
        if (tooltip != null) {
            byte[] tipBytes = tooltip.getBytes(StandardCharsets.UTF_16LE);
            int maxBytes = Math.min(tipBytes.length, 127 * 2);
            MemorySegment.copy(MemorySegment.ofArray(tipBytes), 0, nid, NID_OFFSET_SZTIP, maxBytes);
        }

        try {
            int result = (int) shellNotifyIconW.invokeExact(NIM_ADD, nid);
            return result != 0 ? nid : null;
        } catch (Throwable t) {
            throw new RuntimeException("Shell_NotifyIconW(NIM_ADD) failed", t);
        }
    }

    /**
     * Remove a tray icon.
     * @param nid The NOTIFYICONDATAW segment returned by TrayIcon_Add
     */
    public static boolean TrayIcon_Delete(MemorySegment nid) {
        try {
            int result = (int) shellNotifyIconW.invokeExact(NIM_DELETE, nid);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("Shell_NotifyIconW(NIM_DELETE) failed", t);
        }
    }

    /**
     * Update the tooltip of a tray icon.
     */
    public static boolean TrayIcon_SetTooltip(MemorySegment nid, String tooltip) {
        // Clear old tooltip
        for (int i = 0; i < 256; i++) {
            nid.set(ValueLayout.JAVA_BYTE, NID_OFFSET_SZTIP + i, (byte) 0);
        }
        // Write new tooltip
        if (tooltip != null) {
            byte[] tipBytes = tooltip.getBytes(StandardCharsets.UTF_16LE);
            int maxBytes = Math.min(tipBytes.length, 127 * 2);
            MemorySegment.copy(MemorySegment.ofArray(tipBytes), 0, nid, NID_OFFSET_SZTIP, maxBytes);
        }
        nid.set(ValueLayout.JAVA_INT, NID_OFFSET_UFLAGS, NIF_TIP);
        try {
            int result = (int) shellNotifyIconW.invokeExact(NIM_MODIFY, nid);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("Shell_NotifyIconW(NIM_MODIFY) failed", t);
        }
    }

    // ── Window AppUserModelID ────────────────────────────────────

    public static int SetWindowAppUserModelID(MemorySegment hwnd, String appUserModelID) {
        if (hwnd == null || hwnd.address() == 0) {
            return ERR_NULL_HWND;
        }
        if (appUserModelID == null) {
            return ERR_NULL_APPID;
        }

        try (Arena arena = Arena.ofConfined()) {
            // Allocate IID_IPropertyStore GUID
            MemorySegment iid = arena.allocate(GUID_LAYOUT);
            iid.set(ValueLayout.JAVA_INT, 0, IID_PROPERTYSTORE_DATA1);
            iid.set(ValueLayout.JAVA_SHORT, 4, IID_PROPERTYSTORE_DATA2);
            iid.set(ValueLayout.JAVA_SHORT, 6, IID_PROPERTYSTORE_DATA3);
            for (int i = 0; i < 8; i++) {
                iid.set(ValueLayout.JAVA_BYTE, 8 + i, IID_PROPERTYSTORE_DATA4[i]);
            }

            // Allocate pointer to receive IPropertyStore*
            MemorySegment ppv = arena.allocate(ValueLayout.ADDRESS);

            // Call SHGetPropertyStoreForWindow
            int hr = (int) shGetPropertyStoreForWindow.invokeExact(hwnd, iid, ppv);
            if (hr < 0) {
                return hr;  // Return actual HRESULT
            }

            MemorySegment pPropertyStore = ppv.get(ValueLayout.ADDRESS, 0);
            if (pPropertyStore.address() == 0) {
                return ERR_NULL_PROPERTYSTORE;
            }
            // Reinterpret to give segment a size (COM object, need at least vtable pointer)
            pPropertyStore = pPropertyStore.reinterpret(8);

            try {
                // Allocate PROPERTYKEY for PKEY_AppUserModel_ID
                MemorySegment pkey = arena.allocate(PROPERTYKEY_LAYOUT);
                pkey.set(ValueLayout.JAVA_INT, 0, PKEY_APPUSERMODEL_DATA1);
                pkey.set(ValueLayout.JAVA_SHORT, 4, PKEY_APPUSERMODEL_DATA2);
                pkey.set(ValueLayout.JAVA_SHORT, 6, PKEY_APPUSERMODEL_DATA3);
                for (int i = 0; i < 8; i++) {
                    pkey.set(ValueLayout.JAVA_BYTE, 8 + i, PKEY_APPUSERMODEL_DATA4[i]);
                }
                pkey.set(ValueLayout.JAVA_INT, 16, PKEY_APPUSERMODEL_PID);

                // Allocate the string with CoTaskMemAlloc (matches InitPropVariantFromString behavior)
                // IPropertyStore::SetValue takes ownership of this memory
                byte[] strBytes = appUserModelID.getBytes(StandardCharsets.UTF_16LE);
                long strSize = strBytes.length + 2;  // +2 for null terminator
                MemorySegment strSegment = (MemorySegment) coTaskMemAlloc.invokeExact(strSize);
                if (strSegment.address() == 0) {
                    return E_FAIL;  // CoTaskMemAlloc failed
                }
                strSegment = strSegment.reinterpret(strSize);
                strSegment.copyFrom(MemorySegment.ofArray(strBytes));
                // null terminator is already zero (CoTaskMemAlloc zero-initializes)

                // Allocate PROPVARIANT with VT_LPWSTR
                MemorySegment propVar = arena.allocate(PROPVARIANT_LAYOUT);
                propVar.set(ValueLayout.JAVA_SHORT, 0, VT_LPWSTR);  // vt
                propVar.set(ValueLayout.ADDRESS, 8, strSegment);    // pwszVal

                // Get vtable pointer
                MemorySegment vtable = pPropertyStore.get(ValueLayout.ADDRESS, 0)
                        .reinterpret(8 * 8);

                // SetValue is at index 6 in vtable
                MemorySegment setValuePtr = vtable.get(ValueLayout.ADDRESS, 6 * 8);
                MethodHandle setValue = LINKER.downcallHandle(setValuePtr, IPROPERTYSTORE_SETVALUE_DESC);

                // Call IPropertyStore::SetValue
                // Note: SetValue takes ownership of the CoTaskMemAlloc'd string - do NOT free it
                // Note: No Commit() needed - shell manages persistence automatically
                hr = (int) setValue.invokeExact(pPropertyStore, pkey, propVar);
                return hr;  // Return HRESULT from SetValue (0 = S_OK)

            } finally {
                // Release IPropertyStore
                MemorySegment vtable = pPropertyStore.get(ValueLayout.ADDRESS, 0)
                        .reinterpret(8 * 8);
                MemorySegment releasePtr = vtable.get(ValueLayout.ADDRESS, 2 * 8);
                MethodHandle release = LINKER.downcallHandle(releasePtr, IPROPERTYSTORE_RELEASE_DESC);
                int ignored = (int) release.invokeExact(pPropertyStore);
            }

        } catch (Throwable t) {
            throw new RuntimeException("SetWindowAppUserModelID failed", t);
        }
    }
}
