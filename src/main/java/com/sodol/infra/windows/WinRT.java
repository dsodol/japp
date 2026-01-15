package com.sodol.infra.windows;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;

/**
 * FFM bindings for WinRT initialization and HSTRING handling.
 * Required for Windows 10+ toast notifications and other WinRT APIs.
 *
 * Library: combase.dll
 */
public final class WinRT {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup COMBASE;

    // RO_INIT_TYPE enum
    public static final int RO_INIT_SINGLETHREADED = 0;
    public static final int RO_INIT_MULTITHREADED = 1;

    // Common HRESULTs
    public static final int S_OK = 0;
    public static final int S_FALSE = 1;
    public static final int RPC_E_CHANGED_MODE = 0x80010106;  // Already initialized with different mode

    // GUID layout: Data1(4) + Data2(2) + Data3(2) + Data4(8) = 16 bytes
    public static final StructLayout GUID_LAYOUT = MemoryLayout.structLayout(
        ValueLayout.JAVA_INT.withName("Data1"),
        ValueLayout.JAVA_SHORT.withName("Data2"),
        ValueLayout.JAVA_SHORT.withName("Data3"),
        MemoryLayout.sequenceLayout(8, ValueLayout.JAVA_BYTE).withName("Data4")
    );

    // Method handles
    private static final MethodHandle roInitialize;
    private static final MethodHandle roUninitialize;
    private static final MethodHandle roGetActivationFactory;
    private static final MethodHandle windowsCreateString;
    private static final MethodHandle windowsDeleteString;
    private static final MethodHandle windowsGetStringRawBuffer;

    // Thread-local initialization state
    private static final ThreadLocal<Boolean> initialized = ThreadLocal.withInitial(() -> false);

    static {
        COMBASE = SymbolLookup.libraryLookup("combase", Arena.global());

        // HRESULT RoInitialize(RO_INIT_TYPE initType)
        roInitialize = LINKER.downcallHandle(
            COMBASE.find("RoInitialize").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT)
        );

        // void RoUninitialize()
        roUninitialize = LINKER.downcallHandle(
            COMBASE.find("RoUninitialize").orElseThrow(),
            FunctionDescriptor.ofVoid()
        );

        // HRESULT RoGetActivationFactory(HSTRING activatableClassId, REFIID iid, void** factory)
        roGetActivationFactory = LINKER.downcallHandle(
            COMBASE.find("RoGetActivationFactory").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // HRESULT
                ValueLayout.ADDRESS,     // HSTRING activatableClassId
                ValueLayout.ADDRESS,     // REFIID iid
                ValueLayout.ADDRESS      // void** factory
            )
        );

        // HRESULT WindowsCreateString(PCNZWCH sourceString, UINT32 length, HSTRING* string)
        windowsCreateString = LINKER.downcallHandle(
            COMBASE.find("WindowsCreateString").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // HRESULT
                ValueLayout.ADDRESS,     // PCNZWCH sourceString
                ValueLayout.JAVA_INT,    // UINT32 length
                ValueLayout.ADDRESS      // HSTRING* string
            )
        );

        // HRESULT WindowsDeleteString(HSTRING string)
        windowsDeleteString = LINKER.downcallHandle(
            COMBASE.find("WindowsDeleteString").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // HRESULT
                ValueLayout.ADDRESS      // HSTRING string
            )
        );

        // PCWSTR WindowsGetStringRawBuffer(HSTRING string, UINT32* length)
        windowsGetStringRawBuffer = LINKER.downcallHandle(
            COMBASE.find("WindowsGetStringRawBuffer").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.ADDRESS,     // PCWSTR
                ValueLayout.ADDRESS,     // HSTRING string
                ValueLayout.ADDRESS      // UINT32* length (can be NULL)
            )
        );
    }

    private WinRT() {}

    /**
     * Initialize WinRT on the current thread.
     * Must be called before using any WinRT APIs.
     * Safe to call multiple times (tracks per-thread state).
     *
     * @return true if initialization succeeded or was already done
     */
    public static boolean initialize() {
        if (initialized.get()) {
            return true;
        }

        try {
            int hr = (int) roInitialize.invokeExact(RO_INIT_MULTITHREADED);
            if (hr == S_OK || hr == S_FALSE || hr == RPC_E_CHANGED_MODE) {
                // S_OK = success, S_FALSE = already initialized, RPC_E_CHANGED_MODE = different mode (ok)
                initialized.set(true);
                log.debug("WinRT initialized: HRESULT={}", String.format("0x%08X", hr));
                return true;
            }
            log.error("RoInitialize failed: HRESULT={}", String.format("0x%08X", hr));
            return false;
        } catch (Throwable t) {
            log.error("RoInitialize threw exception", t);
            return false;
        }
    }

    /**
     * Uninitialize WinRT on the current thread.
     */
    public static void uninitialize() {
        if (!initialized.get()) {
            return;
        }
        try {
            roUninitialize.invokeExact();
            initialized.set(false);
            log.debug("WinRT uninitialized");
        } catch (Throwable t) {
            log.error("RoUninitialize threw exception", t);
        }
    }

    /**
     * Get an activation factory for a WinRT class.
     *
     * @param arena        Arena for memory allocation
     * @param className    WinRT class name (e.g., "Windows.UI.Notifications.ToastNotificationManager")
     * @param iidData1-4   GUID components for the interface ID
     * @return MemorySegment pointing to the factory, or null on error
     */
    public static MemorySegment getActivationFactory(Arena arena, String className,
            int iidData1, short iidData2, short iidData3, byte[] iidData4) {

        if (!initialized.get()) {
            if (!initialize()) {
                return null;
            }
        }

        try {
            // Create HSTRING for class name
            MemorySegment hString = createString(arena, className);
            if (hString == null) {
                return null;
            }

            try {
                // Allocate IID GUID
                MemorySegment iid = allocateGuid(arena, iidData1, iidData2, iidData3, iidData4);

                // Allocate pointer for factory
                MemorySegment ppFactory = arena.allocate(ValueLayout.ADDRESS);

                int hr = (int) roGetActivationFactory.invokeExact(hString, iid, ppFactory);
                if (hr < 0) {
                    log.error("RoGetActivationFactory failed for {}: HRESULT={}",
                        className, String.format("0x%08X", hr));
                    return null;
                }

                MemorySegment factory = ppFactory.get(ValueLayout.ADDRESS, 0);
                if (factory.address() == 0) {
                    log.error("RoGetActivationFactory returned null for {}", className);
                    return null;
                }

                return factory.reinterpret(8);  // Need at least vtable pointer

            } finally {
                deleteString(hString);
            }

        } catch (Throwable t) {
            log.error("getActivationFactory failed for {}", className, t);
            return null;
        }
    }

    /**
     * Create an HSTRING from a Java string.
     *
     * @param arena Arena for temporary allocation
     * @param str   Java string
     * @return HSTRING (as MemorySegment), or null on error. Caller must call deleteString().
     */
    public static MemorySegment createString(Arena arena, String str) {
        try {
            // Convert to UTF-16LE (Windows wide chars)
            byte[] bytes = str.getBytes(StandardCharsets.UTF_16LE);
            int charCount = str.length();

            // Allocate buffer for the string
            MemorySegment strBuf = arena.allocate(bytes.length);
            strBuf.copyFrom(MemorySegment.ofArray(bytes));

            // Allocate pointer for HSTRING result
            MemorySegment pHString = arena.allocate(ValueLayout.ADDRESS);

            int hr = (int) windowsCreateString.invokeExact(strBuf, charCount, pHString);
            if (hr < 0) {
                log.error("WindowsCreateString failed: HRESULT={}", String.format("0x%08X", hr));
                return null;
            }

            return pHString.get(ValueLayout.ADDRESS, 0);

        } catch (Throwable t) {
            log.error("createString failed", t);
            return null;
        }
    }

    /**
     * Delete an HSTRING.
     *
     * @param hString HSTRING to delete
     */
    public static void deleteString(MemorySegment hString) {
        if (hString == null || hString.address() == 0) {
            return;
        }
        try {
            int ignored = (int) windowsDeleteString.invokeExact(hString);
        } catch (Throwable t) {
            log.error("deleteString failed", t);
        }
    }

    /**
     * Get the raw buffer from an HSTRING.
     *
     * @param hString HSTRING to read
     * @param maxChars Maximum characters to read
     * @return Java string, or null on error
     */
    public static String getStringBuffer(MemorySegment hString, int maxChars) {
        if (hString == null || hString.address() == 0) {
            return null;
        }
        try {
            MemorySegment buffer = (MemorySegment) windowsGetStringRawBuffer.invokeExact(hString, MemorySegment.NULL);
            if (buffer.address() == 0) {
                return null;
            }
            buffer = buffer.reinterpret((long) maxChars * 2);

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < maxChars; i++) {
                char c = (char) buffer.get(ValueLayout.JAVA_SHORT, i * 2L);
                if (c == 0) break;
                sb.append(c);
            }
            return sb.toString();

        } catch (Throwable t) {
            log.error("getStringBuffer failed", t);
            return null;
        }
    }

    /**
     * Allocate a GUID structure.
     */
    public static MemorySegment allocateGuid(Arena arena, int data1, short data2, short data3, byte[] data4) {
        MemorySegment guid = arena.allocate(GUID_LAYOUT);
        guid.set(ValueLayout.JAVA_INT, 0, data1);
        guid.set(ValueLayout.JAVA_SHORT, 4, data2);
        guid.set(ValueLayout.JAVA_SHORT, 6, data3);
        for (int i = 0; i < 8; i++) {
            guid.set(ValueLayout.JAVA_BYTE, 8 + i, data4[i]);
        }
        return guid;
    }

    /**
     * Release a COM object (call IUnknown::Release).
     */
    public static void release(MemorySegment comObject) {
        if (comObject == null || comObject.address() == 0) {
            return;
        }
        try {
            MemorySegment vtable = comObject.get(ValueLayout.ADDRESS, 0).reinterpret(8 * 8);
            MemorySegment releasePtr = vtable.get(ValueLayout.ADDRESS, 2 * 8L);  // Release at index 2
            MethodHandle release = LINKER.downcallHandle(releasePtr,
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            int ignored = (int) release.invokeExact(comObject);
        } catch (Throwable t) {
            log.error("release failed", t);
        }
    }

    /**
     * Get the linker for creating additional method handles.
     */
    public static Linker getLinker() {
        return LINKER;
    }
}
