package com.sodol.infra.windows;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * FFM bindings to Windows ntdll.dll.
 * Provides low-level NT API functions not exposed by kernel32.
 */
public final class Ntdll {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup NTDLL;

    // PROCESS_BASIC_INFORMATION struct (x64: 48 bytes)
    // See: https://learn.microsoft.com/en-us/windows/win32/api/winternl/nf-winternl-ntqueryinformationprocess
    public static final StructLayout PROCESS_BASIC_INFORMATION = MemoryLayout.structLayout(
            ValueLayout.JAVA_LONG.withName("ExitStatus"),           // +0  NTSTATUS (padded to 8)
            ValueLayout.JAVA_LONG.withName("PebBaseAddress"),       // +8  PPEB
            ValueLayout.JAVA_LONG.withName("AffinityMask"),         // +16
            ValueLayout.JAVA_LONG.withName("BasePriority"),         // +24
            ValueLayout.JAVA_LONG.withName("UniqueProcessId"),      // +32
            ValueLayout.JAVA_LONG.withName("InheritedFromUniqueProcessId") // +40
    );

    // ProcessBasicInformation class
    public static final int ProcessBasicInformation = 0;

    // Method handles
    private static final MethodHandle ntQueryInformationProcess;

    static {
        NTDLL = SymbolLookup.libraryLookup("ntdll", Arena.global());

        // NTSTATUS NtQueryInformationProcess(
        //     HANDLE ProcessHandle,
        //     PROCESSINFOCLASS ProcessInformationClass,
        //     PVOID ProcessInformation,
        //     ULONG ProcessInformationLength,
        //     PULONG ReturnLength
        // )
        ntQueryInformationProcess = LINKER.downcallHandle(
                NTDLL.find("NtQueryInformationProcess").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // NTSTATUS return
                        ValueLayout.ADDRESS,    // ProcessHandle
                        ValueLayout.JAVA_INT,   // ProcessInformationClass
                        ValueLayout.ADDRESS,    // ProcessInformation
                        ValueLayout.JAVA_INT,   // ProcessInformationLength
                        ValueLayout.ADDRESS     // ReturnLength
                )
        );
    }

    private Ntdll() {}

    /**
     * Query process information.
     *
     * @param hProcess Process handle (from OpenProcess)
     * @param processInformationClass Type of info to query (e.g., ProcessBasicInformation = 0)
     * @param processInformation Buffer to receive info
     * @param processInformationLength Size of buffer
     * @param returnLength Optional, receives actual size written
     * @return NTSTATUS (0 = success)
     */
    public static int NtQueryInformationProcess(MemorySegment hProcess, int processInformationClass,
                                                 MemorySegment processInformation, int processInformationLength,
                                                 MemorySegment returnLength) {
        try {
            return (int) ntQueryInformationProcess.invokeExact(
                    hProcess, processInformationClass, processInformation, processInformationLength, returnLength);
        } catch (Throwable t) {
            throw new RuntimeException("NtQueryInformationProcess failed", t);
        }
    }
}
