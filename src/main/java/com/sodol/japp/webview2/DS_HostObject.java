package com.sodol.japp.webview2;

import com.sodol.japp.webview2.ffi.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Creates an IDispatch COM object that can be exposed to JavaScript via AddHostObjectToScript.
 * JavaScript can call methods registered on this object.
 *
 * All COM callbacks are wrapped in try-catch to prevent crashes.
 */
public class DS_HostObject {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // HRESULT values
    private static final int S_OK = 0;
    private static final int E_FAIL = 0x80004005;
    private static final int E_NOTIMPL = 0x80004001;
    private static final int E_NOINTERFACE = 0x80004002;
    private static final int DISP_E_UNKNOWNNAME = 0x80020006;
    private static final int DISP_E_MEMBERNOTFOUND = 0x80020003;
    private static final int DISP_E_EXCEPTION = 0x80020009;

    // VARIANT type constants
    private static final short VT_EMPTY = 0;
    private static final short VT_I4 = 3;
    private static final short VT_R8 = 5;
    private static final short VT_BSTR = 8;
    private static final short VT_DISPATCH = 9;
    private static final short VT_BOOL = 11;

    // Well-known GUIDs (in memory layout: Data1 LE, Data2 LE, Data3 LE, Data4 BE)
    // IID_IUnknown = {00000000-0000-0000-C000-000000000046}
    private static final byte[] IID_IUnknown = new byte[] {
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
        (byte)0xC0, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x46
    };
    // IID_IDispatch = {00020400-0000-0000-C000-000000000046}
    private static final byte[] IID_IDispatch = new byte[] {
        0x00, 0x04, 0x02, 0x00, 0x00, 0x00, 0x00, 0x00,
        (byte)0xC0, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x46
    };
    // IID_IAgileObject = {94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90} - marker interface for agile objects
    private static final byte[] IID_IAgileObject = new byte[] {
        (byte)0x94, 0x2B, (byte)0xEA, (byte)0x94,
        (byte)0xCC, (byte)0xE9,
        (byte)0xE0, 0x49,
        (byte)0xC0, (byte)0xFF, (byte)0xEE, 0x64, (byte)0xCA, (byte)0x8F, 0x5B, (byte)0x90
    };

    private final Arena arena;
    private final Map<String, Integer> nameToDispId = new HashMap<>();
    private final Map<Integer, HostMethodHandler> dispIdToHandler = new HashMap<>();
    private int nextDispId = 1;

    private MemorySegment dispatchInstance;
    private MemorySegment dispatchVtbl;
    private final AtomicInteger refCount = new AtomicInteger(1);

    private final String objectName;

    /**
     * Handler for a method exposed to JavaScript.
     */
    @FunctionalInterface
    public interface HostMethodHandler {
        Object invoke(Object[] args);
    }

    public DS_HostObject(String objectName) {
        this.arena = Arena.ofShared();
        this.objectName = objectName;
    }

    /**
     * Registers a method that JavaScript can call.
     */
    public void addMethod(String name, HostMethodHandler handler) {
        int dispId = nextDispId++;
        nameToDispId.put(name.toLowerCase(), dispId);
        dispIdToHandler.put(dispId, handler);
        // if (log.isDebugEnabled()) {
        //     log.debug("Registered method '{}' with DISPID {}", name, dispId);
        // }
    }

    /**
     * Creates the IDispatch COM object and returns a pointer to it.
     */
    public MemorySegment createDispatch() {
        // if (log.isInfoEnabled()) {
        //     log.info("Creating IDispatch for '{}'", objectName);
        // }

        // Allocate vtbl
        dispatchVtbl = arena.allocate(IDispatchVtbl.layout());

        // Set up vtbl function pointers - all wrapped in try-catch
        IDispatchVtbl.QueryInterface(dispatchVtbl,
            IDispatchVtbl.QueryInterface.allocate(this::safeQueryInterface, arena));
        IDispatchVtbl.AddRef(dispatchVtbl,
            IDispatchVtbl.AddRef.allocate(this::safeAddRef, arena));
        IDispatchVtbl.Release(dispatchVtbl,
            IDispatchVtbl.Release.allocate(this::safeRelease, arena));
        IDispatchVtbl.GetTypeInfoCount(dispatchVtbl,
            IDispatchVtbl.GetTypeInfoCount.allocate(this::safeGetTypeInfoCount, arena));
        IDispatchVtbl.GetTypeInfo(dispatchVtbl,
            IDispatchVtbl.GetTypeInfo.allocate(this::safeGetTypeInfo, arena));
        IDispatchVtbl.GetIDsOfNames(dispatchVtbl,
            IDispatchVtbl.GetIDsOfNames.allocate(this::safeGetIDsOfNames, arena));
        IDispatchVtbl.Invoke(dispatchVtbl,
            IDispatchVtbl.Invoke.allocate(this::safeInvokeMethod, arena));

        // Allocate the IDispatch instance (just a pointer to vtbl)
        dispatchInstance = arena.allocate(IDispatch.layout());
        IDispatch.lpVtbl(dispatchInstance, dispatchVtbl);

        // if (log.isInfoEnabled()) {
        //     log.info("IDispatch created at {}", dispatchInstance);
        // }
        return dispatchInstance;
    }

    // ========== Safe wrappers - NEVER throw ==========

    private int safeQueryInterface(MemorySegment thisPtr, MemorySegment riid, MemorySegment ppvObject) {
        try {
            return queryInterface(thisPtr, riid, ppvObject);
        } catch (Throwable t) {
            log.error("QueryInterface CRASHED", t);
            return E_FAIL;
        }
    }

    private int safeAddRef(MemorySegment thisPtr) {
        try {
            return addRef(thisPtr);
        } catch (Throwable t) {
            log.error("AddRef CRASHED", t);
            return 1;
        }
    }

    private int safeRelease(MemorySegment thisPtr) {
        try {
            return release(thisPtr);
        } catch (Throwable t) {
            log.error("Release CRASHED", t);
            return 0;
        }
    }

    private int safeGetTypeInfoCount(MemorySegment thisPtr, MemorySegment pctinfo) {
        try {
            return getTypeInfoCount(thisPtr, pctinfo);
        } catch (Throwable t) {
            log.error("GetTypeInfoCount CRASHED", t);
            return E_FAIL;
        }
    }

    private int safeGetTypeInfo(MemorySegment thisPtr, int iTInfo, int lcid, MemorySegment ppTInfo) {
        try {
            return getTypeInfo(thisPtr, iTInfo, lcid, ppTInfo);
        } catch (Throwable t) {
            log.error("GetTypeInfo CRASHED", t);
            return E_FAIL;
        }
    }

    private int safeGetIDsOfNames(MemorySegment thisPtr, MemorySegment riid, MemorySegment rgszNames,
                                   int cNames, int lcid, MemorySegment rgDispId) {
        try {
            return getIDsOfNames(thisPtr, riid, rgszNames, cNames, lcid, rgDispId);
        } catch (Throwable t) {
            log.error("GetIDsOfNames CRASHED", t);
            return E_FAIL;
        }
    }

    private int safeInvokeMethod(MemorySegment thisPtr, int dispIdMember, MemorySegment riid,
                                  int lcid, short wFlags, MemorySegment pDispParams,
                                  MemorySegment pVarResult, MemorySegment pExcepInfo, MemorySegment puArgErr) {
        try {
            return invokeMethod(thisPtr, dispIdMember, riid, lcid, wFlags, pDispParams, pVarResult, pExcepInfo, puArgErr);
        } catch (Throwable t) {
            log.error("Invoke CRASHED", t);
            // Try to set empty result to prevent further issues
            trySetEmptyResult(pVarResult);
            return DISP_E_EXCEPTION;
        }
    }

    private void trySetEmptyResult(MemorySegment pVarResult) {
        try {
            if (pVarResult != null && !pVarResult.equals(MemorySegment.NULL)) {
                MemorySegment variant = pVarResult.reinterpret(tagVARIANT.sizeof(), arena, null);
                variant.fill((byte) 0);
                tagVARIANT.vt(variant, VT_EMPTY);
            }
        } catch (Throwable ignored) {
            // Ignore - we're already in error recovery
        }
    }

    // ========== IUnknown methods ==========

    private int queryInterface(MemorySegment thisPtr, MemorySegment riid, MemorySegment ppvObject) {
        if (riid == null || riid.equals(MemorySegment.NULL)) {
            // log.info("QueryInterface: riid is null");
            return E_FAIL;
        }
        if (ppvObject == null || ppvObject.equals(MemorySegment.NULL)) {
            // log.info("QueryInterface: ppvObject is null");
            return E_FAIL;
        }

        byte[] requestedIid = riid.reinterpret(16, arena, null).toArray(ValueLayout.JAVA_BYTE);
        // String iidString = bytesToGuidString(requestedIid);

        boolean isIUnknown = java.util.Arrays.equals(requestedIid, IID_IUnknown);
        boolean isIDispatch = java.util.Arrays.equals(requestedIid, IID_IDispatch);
        boolean isIAgileObject = java.util.Arrays.equals(requestedIid, IID_IAgileObject);

        if (isIUnknown || isIDispatch || isIAgileObject) {
            ppvObject.reinterpret(8, arena, null).set(ValueLayout.ADDRESS, 0, dispatchInstance);
            addRef(thisPtr);
            // String ifaceName = isIUnknown ? "IUnknown" : (isIDispatch ? "IDispatch" : "IAgileObject");
            // log.info("QueryInterface: {} -> S_OK (returning this)", iidString);
            return S_OK;
        }

        ppvObject.reinterpret(8, arena, null).set(ValueLayout.ADDRESS, 0, MemorySegment.NULL);
        // log.info("QueryInterface: {} -> E_NOINTERFACE", iidString);
        return E_NOINTERFACE;
    }

    /**
     * Converts raw GUID bytes (as stored in memory) to human-readable format.
     * GUID struct: Data1 (4 bytes LE), Data2 (2 bytes LE), Data3 (2 bytes LE), Data4 (8 bytes)
     */
    private static String bytesToGuidString(byte[] bytes) {
        if (bytes.length != 16) return "[invalid GUID]";

        // Data1: 4 bytes little-endian
        int data1 = ((bytes[3] & 0xFF) << 24) | ((bytes[2] & 0xFF) << 16) |
                    ((bytes[1] & 0xFF) << 8) | (bytes[0] & 0xFF);
        // Data2: 2 bytes little-endian
        int data2 = ((bytes[5] & 0xFF) << 8) | (bytes[4] & 0xFF);
        // Data3: 2 bytes little-endian
        int data3 = ((bytes[7] & 0xFF) << 8) | (bytes[6] & 0xFF);
        // Data4: 8 bytes as-is
        StringBuilder data4 = new StringBuilder();
        for (int i = 8; i < 16; i++) {
            data4.append(String.format("%02X", bytes[i] & 0xFF));
            if (i == 9) data4.append("-");
        }

        return String.format("{%08X-%04X-%04X-%s}", data1, data2, data3, data4);
    }

    private int addRef(MemorySegment thisPtr) {
        int count = refCount.incrementAndGet();
        // log.trace("AddRef: count={}", count);
        return count;
    }

    private int release(MemorySegment thisPtr) {
        int count = refCount.decrementAndGet();
        // log.trace("Release: count={}", count);
        return count;
    }

    // ========== IDispatch methods ==========

    private int getTypeInfoCount(MemorySegment thisPtr, MemorySegment pctinfo) {
        // log.trace("GetTypeInfoCount called");
        if (pctinfo != null && !pctinfo.equals(MemorySegment.NULL)) {
            pctinfo.reinterpret(4, arena, null).set(ValueLayout.JAVA_INT, 0, 0);
        }
        return S_OK;
    }

    private int getTypeInfo(MemorySegment thisPtr, int iTInfo, int lcid, MemorySegment ppTInfo) {
        // log.trace("GetTypeInfo called");
        return E_NOTIMPL;
    }

    private int getIDsOfNames(MemorySegment thisPtr, MemorySegment riid, MemorySegment rgszNames,
                              int cNames, int lcid, MemorySegment rgDispId) {
        // log.info(">>> GetIDsOfNames called, cNames={}", cNames);
        // log.info("    Registered methods: {}", nameToDispId.keySet());

        if (cNames <= 0) {
            // log.info("    cNames <= 0, returning S_OK");
            return S_OK;
        }
        if (rgszNames == null || rgszNames.equals(MemorySegment.NULL)) {
            // log.info("    rgszNames is null, returning E_FAIL");
            return E_FAIL;
        }
        if (rgDispId == null || rgDispId.equals(MemorySegment.NULL)) {
            // log.info("    rgDispId is null, returning E_FAIL");
            return E_FAIL;
        }

        MemorySegment dispIds = rgDispId.reinterpret(cNames * 4L, arena, null);
        MemorySegment namePointers = rgszNames.reinterpret(cNames * 8L, arena, null);

        int result = S_OK;
        for (int i = 0; i < cNames; i++) {
            MemorySegment namePtr = namePointers.getAtIndex(ValueLayout.ADDRESS, i);
            String name = safeReadWideString(namePtr);
            String nameLower = name.toLowerCase();

            // log.info("    Looking up name[{}]: '{}' (lowercase: '{}')", i, name, nameLower);

            Integer dispId = nameToDispId.get(nameLower);
            if (dispId != null) {
                dispIds.setAtIndex(ValueLayout.JAVA_INT, i, dispId);
                // log.info("    FOUND: '{}' -> DISPID {}", name, dispId);
            } else {
                dispIds.setAtIndex(ValueLayout.JAVA_INT, i, -1); // DISPID_UNKNOWN
                result = DISP_E_UNKNOWNNAME;
                // log.info("    NOT FOUND: '{}' -> UNKNOWN", name);
            }
        }

        // log.info("    GetIDsOfNames returning 0x{}", Integer.toHexString(result));
        return result;
    }

    // CYCLIC_METHOD_MARKER constant
    private static final short CYCLIC_METHOD_MARKER = (short) 0xCCCC;  // Marker to prevent infinite loop

    // CYCLIC_METHOD_MARKER dispatch flags
    private static final short DISPATCH_METHOD = 1;
    private static final short DISPATCH_PROPERTYGET = 2;

    private int invokeMethod(MemorySegment thisPtr, int dispIdMember, MemorySegment riid,
                             int lcid, short wFlags, MemorySegment pDispParams,
                             MemorySegment pVarResult, MemorySegment pExcepInfo, MemorySegment puArgErr) {
        // log.info(">>> Invoke called, dispId={}, flags={} (METHOD={}, PROPERTYGET={})",
        //         dispIdMember, wFlags,
        //         (wFlags & DISPATCH_METHOD) != 0,
        //         (wFlags & DISPATCH_PROPERTYGET) != 0);

        HostMethodHandler handler = dispIdToHandler.get(dispIdMember);
        if (handler == null) {
            log.warn("Invoke: unknown DISPID {}", dispIdMember);
            return DISP_E_MEMBERNOTFOUND;
        }

        // If this is a PROPERTYGET-only call (no METHOD flag), return MEMBERNOTFOUND
        // This signals WebView2 to retry with DISPATCH_METHOD and include arguments
        if ((wFlags & DISPATCH_METHOD) == 0 && (wFlags & DISPATCH_PROPERTYGET) != 0) {
            // log.info("Invoke: PROPERTYGET without METHOD flag - returning DISP_E_MEMBERNOTFOUND to trigger METHOD call");
            return DISP_E_MEMBERNOTFOUND;
        }

        // Extract arguments from DISPPARAMS
        Object[] args = safeExtractArguments(pDispParams);
        // log.debug("Invoke: calling handler with {} args", args.length);

        Object result = null;
        try {
            result = handler.invoke(args);
            // log.debug("Invoke: handler returned: {} (type: {})", result,
            //           result != null ? result.getClass().getSimpleName() : "null");
        } catch (Throwable t) {
            log.error("Invoke: handler threw exception", t);
            // Don't crash - just return empty
            trySetEmptyResult(pVarResult);
            return S_OK; // Return S_OK with empty result rather than error
        }

        // Set return value if requested
        if (pVarResult != null && !pVarResult.equals(MemorySegment.NULL)) {
            safeSetVariantResult(pVarResult, result);
        }

        return S_OK;
    }

    // ========== Safe helper methods ==========

    private Object[] safeExtractArguments(MemorySegment pDispParams) {
        try {
            return extractArguments(pDispParams);
        } catch (Throwable t) {
            log.error("extractArguments CRASHED", t);
            return new Object[0];
        }
    }

    private Object[] extractArguments(MemorySegment pDispParams) {
        if (pDispParams == null || pDispParams.equals(MemorySegment.NULL)) {
            // log.info("extractArguments: pDispParams is null");
            return new Object[0];
        }

        // log.info("extractArguments: pDispParams address = 0x{}", Long.toHexString(pDispParams.address()));

        MemorySegment dispParams = pDispParams.reinterpret(tagDISPPARAMS.sizeof(), arena, null);
        int cArgs = tagDISPPARAMS.cArgs(dispParams);
        int cNamedArgs = tagDISPPARAMS.cNamedArgs(dispParams);
        MemorySegment rgvarg = tagDISPPARAMS.rgvarg(dispParams);
        MemorySegment rgdispidNamedArgs = tagDISPPARAMS.rgdispidNamedArgs(dispParams);

        // log.info("extractArguments: cArgs={}, cNamedArgs={}, rgvarg=0x{}, rgdispidNamedArgs=0x{}",
        //         cArgs, cNamedArgs,
        //         rgvarg != null ? Long.toHexString(rgvarg.address()) : "null",
        //         rgdispidNamedArgs != null ? Long.toHexString(rgdispidNamedArgs.address()) : "null");

        if (cArgs <= 0) {
            return new Object[0];
        }

        if (rgvarg == null || rgvarg.equals(MemorySegment.NULL)) {
            return new Object[0];
        }

        // DISPPARAMS.rgvarg is in reverse order
        Object[] args = new Object[cArgs];
        long variantSize = tagVARIANT.sizeof();
        MemorySegment variants = rgvarg.reinterpret(cArgs * variantSize, arena, null);

        for (int i = 0; i < cArgs; i++) {
            // Arguments are in reverse order in rgvarg
            int argIndex = cArgs - 1 - i;
            MemorySegment variant = variants.asSlice(argIndex * variantSize, variantSize);
            args[i] = safeVariantToJava(variant);
            // log.trace("Arg[{}] = {}", i, args[i]);
        }

        return args;
    }

    private Object safeVariantToJava(MemorySegment variant) {
        try {
            return variantToJava(variant);
        } catch (Throwable t) {
            log.error("variantToJava CRASHED", t);
            return null;
        }
    }

    private Object variantToJava(MemorySegment variant) {
        if (variant == null || variant.equals(MemorySegment.NULL)) {
            return null;
        }

        short vt = tagVARIANT.vt(variant);
        // log.trace("variantToJava: vt={}", vt);

        return switch (vt) {
            case VT_EMPTY -> null;
            case VT_I4 -> tagVARIANT.lVal(variant);
            case VT_R8 -> tagVARIANT.dblVal(variant);
            case VT_BSTR -> {
                MemorySegment bstr = tagVARIANT.bstrVal(variant);
                yield (bstr == null || bstr.equals(MemorySegment.NULL)) ? null : safeReadBstr(bstr);
            }
            case VT_BOOL -> tagVARIANT.boolVal(variant) != 0;
            default -> {
                log.warn("Unsupported VARIANT type: {}", vt);
                yield null;
            }
        };
    }

    private void safeSetVariantResult(MemorySegment pVarResult, Object value) {
        try {
            setVariantResult(pVarResult, value);
        } catch (Throwable t) {
            log.error("setVariantResult CRASHED for value: {} (type: {})",
                      value, value != null ? value.getClass().getSimpleName() : "null", t);
            trySetEmptyResult(pVarResult);
        }
    }

    private void setVariantResult(MemorySegment pVarResult, Object value) {
        if (pVarResult == null || pVarResult.equals(MemorySegment.NULL)) {
            return;
        }

        MemorySegment variant = pVarResult.reinterpret(tagVARIANT.sizeof(), arena, null);

        // Clear the variant
        variant.fill((byte) 0);

        if (value == null) {
            tagVARIANT.vt(variant, VT_EMPTY);
        } else if (value instanceof Integer i) {
            tagVARIANT.vt(variant, VT_I4);
            tagVARIANT.lVal(variant, i);
        } else if (value instanceof Long l) {
            // Convert Long to int for VT_I4
            tagVARIANT.vt(variant, VT_I4);
            tagVARIANT.lVal(variant, l.intValue());
        } else if (value instanceof Double d) {
            tagVARIANT.vt(variant, VT_R8);
            tagVARIANT.dblVal(variant, d);
        } else if (value instanceof Float f) {
            tagVARIANT.vt(variant, VT_R8);
            tagVARIANT.dblVal(variant, f.doubleValue());
        } else if (value instanceof Boolean b) {
            tagVARIANT.vt(variant, VT_BOOL);
            tagVARIANT.boolVal(variant, (short) (b ? -1 : 0));
        } else if (value instanceof String s) {
            // Use SysAllocString from oleaut32.dll for proper BSTR
            MemorySegment bstr = sysAllocString(s);
            if (bstr != null && !bstr.equals(MemorySegment.NULL)) {
                tagVARIANT.vt(variant, VT_BSTR);
                tagVARIANT.bstrVal(variant, bstr);
            } else {
                log.warn("SysAllocString failed for string: {}", s);
                tagVARIANT.vt(variant, VT_EMPTY);
            }
        } else {
            log.warn("Unsupported return type: {}, returning empty", value.getClass().getName());
            tagVARIANT.vt(variant, VT_EMPTY);
        }
    }

    private String safeReadWideString(MemorySegment ptr) {
        try {
            return readWideString(ptr);
        } catch (Throwable t) {
            log.error("readWideString CRASHED", t);
            return "";
        }
    }

    private String readWideString(MemorySegment ptr) {
        if (ptr == null || ptr.equals(MemorySegment.NULL)) {
            return "";
        }

        // Find null terminator
        MemorySegment unbounded = ptr.reinterpret(Long.MAX_VALUE, arena, null);
        int len = 0;
        while (unbounded.get(ValueLayout.JAVA_SHORT, len * 2L) != 0) {
            len++;
            if (len > 10000) break; // Safety limit
        }

        if (len == 0) {
            return "";
        }

        byte[] bytes = unbounded.asSlice(0, len * 2L).toArray(ValueLayout.JAVA_BYTE);
        return new String(bytes, StandardCharsets.UTF_16LE);
    }

    private String safeReadBstr(MemorySegment bstr) {
        try {
            return readBstr(bstr);
        } catch (Throwable t) {
            log.error("readBstr CRASHED", t);
            return null;
        }
    }

    private String readBstr(MemorySegment bstr) {
        if (bstr == null || bstr.equals(MemorySegment.NULL)) {
            return null;
        }

        // BSTR length is stored 4 bytes before the string data pointer
        // Create a new segment at address-4 to read the length
        long bstrAddr = bstr.address();
        if (bstrAddr < 4) {
            log.warn("readBstr: invalid BSTR address: 0x{}", Long.toHexString(bstrAddr));
            return null;
        }

        MemorySegment lengthPtr = MemorySegment.ofAddress(bstrAddr - 4).reinterpret(4, arena, null);
        int byteLength = lengthPtr.get(ValueLayout.JAVA_INT, 0);

        // log.trace("readBstr: addr=0x{}, byteLength={}", Long.toHexString(bstrAddr), byteLength);

        if (byteLength <= 0) {
            return "";
        }

        byte[] bytes = bstr.reinterpret(byteLength, arena, null).toArray(ValueLayout.JAVA_BYTE);
        return new String(bytes, StandardCharsets.UTF_16LE);
    }

    // ========== oleaut32.dll SysAllocString (lazy loaded) ==========

    private static volatile MethodHandle sysAllocStringHandle;

    private static MethodHandle getSysAllocStringHandle() {
        MethodHandle h = sysAllocStringHandle;
        if (h == null) {
            synchronized (DS_HostObject.class) {
                h = sysAllocStringHandle;
                if (h == null) {
                    try {
                        SymbolLookup oleaut32 = SymbolLookup.libraryLookup("oleaut32.dll", Arena.global());
                        MemorySegment addr = oleaut32.findOrThrow("SysAllocString");
                        h = Linker.nativeLinker().downcallHandle(addr,
                                FunctionDescriptor.of(ValueLayout.ADDRESS,  // returns BSTR
                                        ValueLayout.ADDRESS   // LPCOLESTR psz (wide string)
                                ));
                        sysAllocStringHandle = h;
                        // if (log.isTraceEnabled()) {
                        //     log.trace("Loaded SysAllocString from oleaut32.dll");
                        // }
                    } catch (Throwable t) {
                        log.error("Failed to load SysAllocString from oleaut32.dll", t);
                        return null;
                    }
                }
            }
        }
        return h;
    }

    private MemorySegment sysAllocString(String s) {
        if (s == null) {
            return MemorySegment.NULL;
        }

        try {
            MethodHandle h = getSysAllocStringHandle();
            if (h == null) {
                log.error("SysAllocString handle not available");
                return MemorySegment.NULL;
            }

            // Convert string to wide string (null-terminated UTF-16LE)
            byte[] bytes = s.getBytes(StandardCharsets.UTF_16LE);
            MemorySegment wideStr = arena.allocate(bytes.length + 2);
            wideStr.copyFrom(MemorySegment.ofArray(bytes));
            wideStr.set(ValueLayout.JAVA_SHORT, bytes.length, (short) 0);

            MemorySegment bstr = (MemorySegment) h.invokeExact(wideStr);
            // if (log.isTraceEnabled()) {
            //     log.trace("SysAllocString('{}') returned {}", s, bstr);
            // }
            return bstr;
        } catch (Throwable t) {
            log.error("SysAllocString CRASHED for string: {}", s, t);
            return MemorySegment.NULL;
        }
    }
}
