package com.sodol.infra.windows;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Windows process utilities using FFM.
 * Provides access to process information not available through standard Java APIs.
 */
public final class ProcessUtils {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // PEB offsets (x64)
    private static final long PEB_PROCESS_PARAMETERS_OFFSET = 0x20;

    // RTL_USER_PROCESS_PARAMETERS offsets (x64)
    private static final long PARAMS_COMMAND_LINE_OFFSET = 0x70;

    // UNICODE_STRING offsets
    private static final long UNICODE_STRING_LENGTH_OFFSET = 0;
    private static final long UNICODE_STRING_BUFFER_OFFSET = 8;

    private ProcessUtils() {}

    /**
     * Get the command line of a process by PID.
     * Uses Windows API: OpenProcess → NtQueryInformationProcess → ReadProcessMemory.
     *
     * @param pid Process ID
     * @return Command line string, or null if access denied or error
     */
    public static String getCommandLine(long pid) {
        if (pid <= 0) return null;

        // Open process with query and read access
        int access = Kernel32.PROCESS_QUERY_INFORMATION | Kernel32.PROCESS_VM_READ;
        MemorySegment hProcess = Kernel32.OpenProcess(access, false, (int) pid);

        if (hProcess == null || hProcess.address() == 0) {
            log.trace("OpenProcess failed for PID {}", pid);
            return null;
        }

        try (Arena arena = Arena.ofConfined()) {
            // Query PROCESS_BASIC_INFORMATION to get PEB address
            MemorySegment pbi = arena.allocate(Ntdll.PROCESS_BASIC_INFORMATION);
            int status = Ntdll.NtQueryInformationProcess(
                    hProcess,
                    Ntdll.ProcessBasicInformation,
                    pbi,
                    (int) Ntdll.PROCESS_BASIC_INFORMATION.byteSize(),
                    MemorySegment.NULL
            );

            if (status != 0) {
                log.trace("NtQueryInformationProcess failed for PID {}: status=0x{}", pid, Integer.toHexString(status));
                return null;
            }

            // Get PEB base address
            long pebAddress = pbi.get(ValueLayout.JAVA_LONG, 8); // offset +8 = PebBaseAddress
            if (pebAddress == 0) {
                log.trace("PEB address is null for PID {}", pid);
                return null;
            }

            // Read ProcessParameters pointer from PEB
            MemorySegment ptrBuffer = arena.allocate(8);
            if (!Kernel32.ReadProcessMemory(hProcess, pebAddress + PEB_PROCESS_PARAMETERS_OFFSET, ptrBuffer, 8, MemorySegment.NULL)) {
                log.trace("Failed to read ProcessParameters pointer for PID {}", pid);
                return null;
            }
            long processParamsAddress = ptrBuffer.get(ValueLayout.JAVA_LONG, 0);

            if (processParamsAddress == 0) {
                log.trace("ProcessParameters address is null for PID {}", pid);
                return null;
            }

            // Read UNICODE_STRING (CommandLine) from ProcessParameters
            // UNICODE_STRING: Length (2 bytes), MaxLength (2 bytes), padding (4 bytes on x64), Buffer (8 bytes)
            MemorySegment unicodeString = arena.allocate(16);
            if (!Kernel32.ReadProcessMemory(hProcess, processParamsAddress + PARAMS_COMMAND_LINE_OFFSET, unicodeString, 16, MemorySegment.NULL)) {
                log.trace("Failed to read CommandLine UNICODE_STRING for PID {}", pid);
                return null;
            }

            short length = unicodeString.get(ValueLayout.JAVA_SHORT, UNICODE_STRING_LENGTH_OFFSET);
            long bufferAddress = unicodeString.get(ValueLayout.JAVA_LONG, UNICODE_STRING_BUFFER_OFFSET);

            if (length <= 0 || bufferAddress == 0) {
                log.trace("CommandLine is empty for PID {}", pid);
                return null;
            }

            // Read the actual command line string (UTF-16LE)
            MemorySegment cmdLineBuffer = arena.allocate(length);
            if (!Kernel32.ReadProcessMemory(hProcess, bufferAddress, cmdLineBuffer, length, MemorySegment.NULL)) {
                log.trace("Failed to read command line buffer for PID {}", pid);
                return null;
            }

            // Convert UTF-16LE to Java String
            byte[] bytes = cmdLineBuffer.toArray(ValueLayout.JAVA_BYTE);
            return new String(bytes, StandardCharsets.UTF_16LE);

        } catch (Exception e) {
            log.trace("Error getting command line for PID {}: {}", pid, e.getMessage());
            return null;
        } finally {
            Kernel32.CloseHandle(hProcess);
        }
    }
}
