package com.sodol.japp.webview2;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * COM calls by vtable slot, for WebView2 interfaces that have no generated binding class in
 * webview2.ffi. Slot numbers and IIDs are taken from WebView2.h of SDK 1.0.2210.55: the C struct
 * {@code <Interface>Vtbl} lists the methods in slot order, inherited ones first, so slot 0-2 are
 * always QueryInterface, AddRef, Release.
 */
final class ComSupport {

    static final int S_OK = 0;
    static final int E_NOINTERFACE = 0x80004002;
    static final int E_POINTER = 0x80004003;
    /** HRESULT_FROM_WIN32(ERROR_NOT_FOUND). */
    static final int E_NOT_FOUND = 0x80070490;

    static final MemorySegment IID_IUnknown = guid(0x00000000L, 0x0000, 0x0000, 0xC0, 0, 0, 0, 0, 0, 0, 0x46);
    static final MemorySegment IID_ICoreWebView2EnvironmentOptions =
            guid(0x2FDE08A8L, 0x1E9A, 0x4766, 0x8C, 0x05, 0x95, 0xA9, 0xCE, 0xB9, 0xD1, 0xC5);
    static final MemorySegment IID_ICoreWebView2EnvironmentOptions6 =
            guid(0x57D29CC3L, 0xC84F, 0x42A0, 0xB0, 0xE2, 0xEF, 0xFB, 0xD5, 0xE1, 0x79, 0xDE);
    static final MemorySegment IID_ICoreWebView2_4 =
            guid(0x20D02D59L, 0x6DF2, 0x42DC, 0xBD, 0x06, 0xF9, 0x8A, 0x69, 0x4B, 0x13, 0x02);
    static final MemorySegment IID_ICoreWebView2_12 =
            guid(0x35D69927L, 0xBCFA, 0x4566, 0x93, 0x49, 0x6B, 0x3E, 0x0D, 0x15, 0x4C, 0xAC);
    static final MemorySegment IID_ICoreWebView2_15 =
            guid(0x517B2D1DL, 0x7DAE, 0x4A66, 0xA4, 0xF4, 0x10, 0x35, 0x2F, 0xFB, 0x95, 0x18);
    static final MemorySegment IID_ICoreWebView2_13 =
            guid(0xF75F09A8L, 0x667E, 0x4983, 0x88, 0xD6, 0xC8, 0x77, 0x3F, 0x31, 0x5E, 0x84);
    static final MemorySegment IID_ICoreWebView2Profile7 =
            guid(0x7B4C7906L, 0xA1AA, 0x4CB4, 0xB7, 0x23, 0xDB, 0x09, 0xF8, 0x13, 0xD5, 0x41);

    private static final Linker LINKER = Linker.nativeLinker();
    /** Downcall handles taking the function pointer first; named by the argument shape after {@code this}. */
    private static final MethodHandle CALL = LINKER.downcallHandle(FunctionDescriptor.of(JAVA_INT, ADDRESS));
    private static final MethodHandle CALL_P = LINKER.downcallHandle(FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
    private static final MethodHandle CALL_PP = LINKER.downcallHandle(FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));
    private static final MethodHandle CALL_IP = LINKER.downcallHandle(FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS));
    private static final MethodHandle CALL_I = LINKER.downcallHandle(FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
    private static final MethodHandle CALL_L = LINKER.downcallHandle(FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG));

    private static final SymbolLookup OLE32 = SymbolLookup.libraryLookup("ole32.dll", Arena.global());
    private static final MethodHandle CO_TASK_MEM_ALLOC = LINKER.downcallHandle(
            OLE32.findOrThrow("CoTaskMemAlloc"), FunctionDescriptor.of(ADDRESS, JAVA_LONG));
    private static final MethodHandle CO_TASK_MEM_FREE = LINKER.downcallHandle(
            OLE32.findOrThrow("CoTaskMemFree"), FunctionDescriptor.ofVoid(ADDRESS));

    private ComSupport() {}

    /** The function pointer in slot {@code slot} of the COM object's vtable. */
    static MemorySegment slot(MemorySegment comObject, int slot) {
        MemorySegment vtbl = comObject.reinterpret(ADDRESS.byteSize()).get(ADDRESS, 0)
                .reinterpret((slot + 1) * ADDRESS.byteSize());
        return vtbl.getAtIndex(ADDRESS, slot);
    }

    /** HRESULT method(this, ptr). */
    static int call(MemorySegment comObject, int slot, MemorySegment arg) {
        try {
            return (int) CALL_P.invokeExact(slot(comObject, slot), comObject, arg);
        } catch (Throwable t) {
            throw new IllegalStateException("COM call to vtable slot " + slot + " failed", t);
        }
    }

    /** HRESULT method(this, ptr, ptr). */
    static int call(MemorySegment comObject, int slot, MemorySegment arg1, MemorySegment arg2) {
        try {
            return (int) CALL_PP.invokeExact(slot(comObject, slot), comObject, arg1, arg2);
        } catch (Throwable t) {
            throw new IllegalStateException("COM call to vtable slot " + slot + " failed", t);
        }
    }

    /** HRESULT method(this, UINT, ptr). */
    static int call(MemorySegment comObject, int slot, int arg1, MemorySegment arg2) {
        try {
            return (int) CALL_IP.invokeExact(slot(comObject, slot), comObject, arg1, arg2);
        } catch (Throwable t) {
            throw new IllegalStateException("COM call to vtable slot " + slot + " failed", t);
        }
    }

    /** HRESULT method(this, BOOL or UINT). */
    static int call(MemorySegment comObject, int slot, int arg) {
        try {
            return (int) CALL_I.invokeExact(slot(comObject, slot), comObject, arg);
        } catch (Throwable t) {
            throw new IllegalStateException("COM call to vtable slot " + slot + " failed", t);
        }
    }

    /**
     * HRESULT remove_X(this, EventRegistrationToken token). The token is a struct of one int64 passed by
     * value, which the Windows x64 calling convention passes like a plain 64-bit integer.
     */
    static int callWithToken(MemorySegment comObject, int slot, long token) {
        try {
            return (int) CALL_L.invokeExact(slot(comObject, slot), comObject, token);
        } catch (Throwable t) {
            throw new IllegalStateException("COM call to vtable slot " + slot + " failed", t);
        }
    }

    /** IUnknown::Release; returns the remaining reference count. */
    static int release(MemorySegment comObject) {
        try {
            return (int) CALL.invokeExact(slot(comObject, 2), comObject);
        } catch (Throwable t) {
            throw new IllegalStateException("COM Release failed", t);
        }
    }

    /** QueryInterface: the AddRef'd interface pointer, or NULL when the object does not implement it. */
    static MemorySegment queryInterface(MemorySegment comObject, MemorySegment iid, Arena arena) {
        MemorySegment out = arena.allocate(ADDRESS);
        int hr = call(comObject, 0, iid, out);
        return hr == S_OK ? out.get(ADDRESS, 0) : MemorySegment.NULL;
    }

    static boolean sameGuid(MemorySegment a, MemorySegment b) {
        return a.reinterpret(16).mismatch(b.reinterpret(16)) == -1;
    }

    /** Registry form, for logs: {xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx}. */
    static String guidString(MemorySegment guid) {
        MemorySegment g = guid.reinterpret(16);
        StringBuilder sb = new StringBuilder(38);
        sb.append('{').append(String.format("%08x-%04x-%04x-", g.get(ValueLayout.JAVA_INT_UNALIGNED, 0),
                g.get(ValueLayout.JAVA_SHORT_UNALIGNED, 4) & 0xFFFF, g.get(ValueLayout.JAVA_SHORT_UNALIGNED, 6) & 0xFFFF));
        for (int i = 8; i < 16; i++) {
            if (i == 10) sb.append('-');
            sb.append(String.format("%02x", g.get(ValueLayout.JAVA_BYTE, i) & 0xFF));
        }
        return sb.append('}').toString();
    }

    /** A CoTaskMemAlloc'd copy of {@code s}: the form COM [out] strings take; the receiver frees it. */
    static MemorySegment coTaskMemString(String s) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_16LE);
        MemorySegment memory;
        try {
            memory = (MemorySegment) CO_TASK_MEM_ALLOC.invokeExact((long) bytes.length + 2);
        } catch (Throwable t) {
            throw new IllegalStateException("CoTaskMemAlloc failed", t);
        }
        if (memory.address() == 0) throw new OutOfMemoryError("CoTaskMemAlloc returned NULL");
        memory = memory.reinterpret(bytes.length + 2);
        memory.copyFrom(MemorySegment.ofArray(bytes));
        memory.set(ValueLayout.JAVA_SHORT, bytes.length, (short) 0);
        return memory;
    }

    /** Reads an LPWSTR a COM method allocated with CoTaskMemAlloc and frees it; NULL gives null. */
    static String takeCoTaskMemString(MemorySegment pointer) {
        if (pointer.address() == 0) return null;
        MemorySegment unbounded = pointer.reinterpret(Long.MAX_VALUE);
        int length = 0;
        while (unbounded.get(ValueLayout.JAVA_SHORT, length * 2L) != 0) length++;
        byte[] bytes = new byte[length * 2];
        MemorySegment.copy(unbounded, ValueLayout.JAVA_BYTE, 0, bytes, 0, bytes.length);
        try {
            CO_TASK_MEM_FREE.invokeExact(pointer);
        } catch (Throwable t) {
            throw new IllegalStateException("CoTaskMemFree failed", t);
        }
        return new String(bytes, StandardCharsets.UTF_16LE);
    }

    /** A GUID in memory order: Data1..Data3 little-endian, Data4 as 8 bytes. Lives for the whole run. */
    private static MemorySegment guid(long data1, int data2, int data3, int... data4) {
        MemorySegment g = Arena.global().allocate(16);
        g.set(ValueLayout.JAVA_INT_UNALIGNED, 0, (int) data1);
        g.set(ValueLayout.JAVA_SHORT_UNALIGNED, 4, (short) data2);
        g.set(ValueLayout.JAVA_SHORT_UNALIGNED, 6, (short) data3);
        for (int i = 0; i < 8; i++) g.set(ValueLayout.JAVA_BYTE, 8 + i, (byte) data4[i]);
        return g;
    }
}
