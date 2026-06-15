package com.sodol.japp.subapps.terminal;

import com.sodol.infra.windows.Kernel32;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Closeable;
import java.lang.foreign.*;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/**
 * Windows ConPTY wrapper using FFM API.
 * Manages pseudo console lifecycle, pipes, and process.
 */
public class ConPty implements Closeable {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Arena arena;

    // Store handles as raw addresses (long) to avoid MemorySegment lifetime issues
    private long hPCAddr;           // Pseudo console handle
    private long inputWriteAddr;    // We write to this -> shell stdin
    private long outputReadAddr;    // We read from this <- shell stdout
    private long hProcessAddr;      // Child process handle
    private long hThreadAddr;       // Child thread handle

    private volatile boolean closed = false;

    private static final int STILL_ACTIVE = 259;  // Windows constant for process still running

    public ConPty() {
        this.arena = Arena.ofShared();
    }

    // Helper to create a MemorySegment from a raw handle address
    private static MemorySegment handleOf(long addr) {
        return MemorySegment.ofAddress(addr);
    }

    /**
     * Start the pseudo console with the given command.
     * @param command The command to run (e.g., "cmd.exe")
     * @param cols Number of columns
     * @param rows Number of rows
     */
    public void start(String command, short cols, short rows) throws ConPtyException {
        start(command, cols, rows, null);
    }

    /**
     * Start the pseudo console with the given command in a specific working directory.
     * @param command The command to run (e.g., "cmd.exe")
     * @param cols Number of columns
     * @param rows Number of rows
     * @param workingDir Working directory for the process (null = inherit from parent)
     */
    public void start(String command, short cols, short rows, java.nio.file.Path workingDir) throws ConPtyException {
        start(command, cols, rows, workingDir, null);
    }

    /**
     * Start the pseudo console with an optional environment override.
     * @param envOverride extra variables merged over the inherited environment, or
     *                    null to inherit the parent environment unchanged.
     */
    public void start(String command, short cols, short rows, java.nio.file.Path workingDir,
                      Map<String, String> envOverride) throws ConPtyException {
        log.info("Starting ConPTY: command={}, cols={}, rows={}, workingDir={}, envOverride={}",
                command, cols, rows, workingDir, envOverride == null ? null : envOverride.keySet());

        // Allocate handles for pipes
        MemorySegment inputReadSide = arena.allocate(ValueLayout.ADDRESS);
        MemorySegment inputWriteSide = arena.allocate(ValueLayout.ADDRESS);
        MemorySegment outputReadSide = arena.allocate(ValueLayout.ADDRESS);
        MemorySegment outputWriteSide = arena.allocate(ValueLayout.ADDRESS);

        // Create input pipe
        if (!Kernel32.CreatePipe(inputReadSide, inputWriteSide, MemorySegment.NULL, 0)) {
            throw new ConPtyException("CreatePipe (input) failed: " + Kernel32.GetLastError());
        }
        log.debug("Input pipe created");

        // Create output pipe
        if (!Kernel32.CreatePipe(outputReadSide, outputWriteSide, MemorySegment.NULL, 0)) {
            Kernel32.CloseHandle(handleOf(inputReadSide.get(ValueLayout.JAVA_LONG, 0)));
            Kernel32.CloseHandle(handleOf(inputWriteSide.get(ValueLayout.JAVA_LONG, 0)));
            throw new ConPtyException("CreatePipe (output) failed: " + Kernel32.GetLastError());
        }
        log.debug("Output pipe created");

        // Extract handle values as raw addresses
        long inputReadAddr = inputReadSide.get(ValueLayout.JAVA_LONG, 0);
        inputWriteAddr = inputWriteSide.get(ValueLayout.JAVA_LONG, 0);
        outputReadAddr = outputReadSide.get(ValueLayout.JAVA_LONG, 0);
        long outputWriteAddr = outputWriteSide.get(ValueLayout.JAVA_LONG, 0);

        log.debug("Pipe handles: inputRead={}, inputWrite={}, outputRead={}, outputWrite={}",
                  Long.toHexString(inputReadAddr), Long.toHexString(inputWriteAddr),
                  Long.toHexString(outputReadAddr), Long.toHexString(outputWriteAddr));

        // Create pseudo console
        MemorySegment phPC = arena.allocate(ValueLayout.ADDRESS);
        int hr = Kernel32.CreatePseudoConsole(cols, rows, handleOf(inputReadAddr), handleOf(outputWriteAddr), 0, phPC);
        if (hr != 0) {
            cleanupHandles(inputReadAddr, inputWriteAddr, outputReadAddr, outputWriteAddr, 0, 0, 0);
            throw new ConPtyException("CreatePseudoConsole failed: HRESULT=" + Integer.toHexString(hr));
        }
        hPCAddr = phPC.get(ValueLayout.JAVA_LONG, 0);
        log.debug("Pseudo console created: hPC={}", Long.toHexString(hPCAddr));

        // Close the pipe ends that the PTY now owns
        Kernel32.CloseHandle(handleOf(inputReadAddr));
        Kernel32.CloseHandle(handleOf(outputWriteAddr));

        // Prepare STARTUPINFOEXW with attribute list
        // First, get the size needed for the attribute list
        MemorySegment sizeNeeded = arena.allocate(ValueLayout.JAVA_LONG);
        Kernel32.InitializeProcThreadAttributeList(MemorySegment.NULL, 1, 0, sizeNeeded);
        long attrListSize = sizeNeeded.get(ValueLayout.JAVA_LONG, 0);
        log.debug("Attribute list size needed: {}", attrListSize);

        // Allocate and initialize the attribute list
        MemorySegment attrList = arena.allocate(attrListSize);
        if (!Kernel32.InitializeProcThreadAttributeList(attrList, 1, 0, sizeNeeded)) {
            cleanupHandles(0, inputWriteAddr, outputReadAddr, 0, hPCAddr, 0, 0);
            throw new ConPtyException("InitializeProcThreadAttributeList failed: " + Kernel32.GetLastError());
        }

        // Set the pseudo console attribute
        // NOTE: lpValue is the HPCON handle itself (passed as pointer value)
        if (!Kernel32.UpdateProcThreadAttribute(attrList, 0,
                Kernel32.PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE,
                handleOf(hPCAddr), ValueLayout.ADDRESS.byteSize(),
                MemorySegment.NULL, MemorySegment.NULL)) {
            Kernel32.DeleteProcThreadAttributeList(attrList);
            cleanupHandles(0, inputWriteAddr, outputReadAddr, 0, hPCAddr, 0, 0);
            throw new ConPtyException("UpdateProcThreadAttribute failed: " + Kernel32.GetLastError());
        }

        // Allocate STARTUPINFOEXW
        MemorySegment startupInfoEx = arena.allocate(Kernel32.STARTUPINFOEXW_SIZE);
        // Zero it out
        startupInfoEx.fill((byte) 0);
        // Set cb (size of STARTUPINFOW part)
        startupInfoEx.set(ValueLayout.JAVA_INT, Kernel32.SI_CB_OFFSET, Kernel32.STARTUPINFOEXW_SIZE);
        // Set dwFlags to STARTF_USESTDHANDLES - this prevents inheriting parent's console handles
        // The std handles are already zeroed (NULL), which forces child to use the pseudoconsole
        startupInfoEx.set(ValueLayout.JAVA_INT, Kernel32.SI_DWFLAGS_OFFSET, Kernel32.STARTF_USESTDHANDLES);
        // Set lpAttributeList (at offset 104, which is STARTUPINFOW_SIZE)
        startupInfoEx.set(ValueLayout.ADDRESS, Kernel32.STARTUPINFOW_SIZE, attrList);

        // Allocate PROCESS_INFORMATION
        MemorySegment processInfo = arena.allocate(Kernel32.PROCESS_INFORMATION_SIZE);
        processInfo.fill((byte) 0);

        // Convert command to wide string
        MemorySegment cmdLine = toWideString(command);

        // Convert working directory to wide string (null = inherit from parent)
        MemorySegment workingDirStr = (workingDir != null)
                ? toWideString(workingDir.toString())
                : MemorySegment.NULL;

        // Create the process
        // ONLY use EXTENDED_STARTUPINFO_PRESENT - do NOT use CREATE_NO_WINDOW
        int creationFlags = Kernel32.EXTENDED_STARTUPINFO_PRESENT;

        // Custom environment (null lpEnvironment = inherit parent). A non-NULL block
        // REPLACES the child env, so buildEnvBlock merges the parent env with the override.
        MemorySegment envBlock = MemorySegment.NULL;
        if (envOverride != null && !envOverride.isEmpty()) {
            envBlock = buildEnvBlock(envOverride);
            creationFlags |= Kernel32.CREATE_UNICODE_ENVIRONMENT;
        }

        if (!Kernel32.CreateProcessW(
                MemorySegment.NULL,  // lpApplicationName
                cmdLine,             // lpCommandLine
                MemorySegment.NULL,  // lpProcessAttributes
                MemorySegment.NULL,  // lpThreadAttributes
                0,                   // bInheritHandles = FALSE
                creationFlags,       // dwCreationFlags
                envBlock,            // lpEnvironment
                workingDirStr,       // lpCurrentDirectory
                startupInfoEx,       // lpStartupInfo
                processInfo          // lpProcessInformation
        )) {
            Kernel32.DeleteProcThreadAttributeList(attrList);
            cleanupHandles(0, inputWriteAddr, outputReadAddr, 0, hPCAddr, 0, 0);
            throw new ConPtyException("CreateProcessW failed: " + Kernel32.GetLastError());
        }

        // Extract process and thread handles
        hProcessAddr = processInfo.get(ValueLayout.JAVA_LONG, Kernel32.PI_HPROCESS_OFFSET);
        hThreadAddr = processInfo.get(ValueLayout.JAVA_LONG, Kernel32.PI_HTHREAD_OFFSET);

        // Get and log PID
        int pid = Kernel32.GetProcessId(handleOf(hProcessAddr));
        log.info("Process created: PID={}, hProcess=0x{}, hThread=0x{}",
                 pid, Long.toHexString(hProcessAddr), Long.toHexString(hThreadAddr));

        // Verify process is still running
        int exitCode = getProcessExitCode();
        if (exitCode != STILL_ACTIVE) {
            log.error("Process exited immediately with code {}", exitCode);
            Kernel32.DeleteProcThreadAttributeList(attrList);
            cleanupHandles(0, inputWriteAddr, outputReadAddr, 0, hPCAddr, hProcessAddr, hThreadAddr);
            throw new ConPtyException("Process exited immediately with code " + exitCode);
        }
        log.info("Process verified running (STILL_ACTIVE)");

        // Cleanup attribute list (process is running, we don't need it anymore)
        Kernel32.DeleteProcThreadAttributeList(attrList);
    }

    /**
     * Read data from the pseudo console output.
     * @param buffer Buffer to read into
     * @return Number of bytes read, or -1 if closed/error
     */
    public int read(byte[] buffer) {
        if (closed || outputReadAddr == 0) {
            return -1;
        }

        try (Arena readArena = Arena.ofConfined()) {
            MemorySegment nativeBuf = readArena.allocate(buffer.length);
            MemorySegment bytesRead = readArena.allocate(ValueLayout.JAVA_INT);

            boolean success = Kernel32.ReadFile(handleOf(outputReadAddr), nativeBuf, buffer.length, bytesRead, MemorySegment.NULL);
            if (!success) {
                int error = Kernel32.GetLastError();
                if (error == 109) { // ERROR_BROKEN_PIPE - process exited
                    log.debug("ReadFile: broken pipe (process exited)");
                    return -1;
                }
                log.warn("ReadFile failed: error={}", error);
                return -1;
            }

            int numRead = bytesRead.get(ValueLayout.JAVA_INT, 0);
            if (numRead > 0) {
                MemorySegment.copy(nativeBuf, ValueLayout.JAVA_BYTE, 0, buffer, 0, numRead);
            }
            return numRead;
        }
    }

    /**
     * Write data to the pseudo console input.
     * @param data Data to write
     * @return true if successful
     */
    public boolean write(byte[] data) {
        if (closed || inputWriteAddr == 0) {
            return false;
        }

        try (Arena writeArena = Arena.ofConfined()) {
            MemorySegment nativeBuf = writeArena.allocate(data.length);
            MemorySegment.copy(data, 0, nativeBuf, ValueLayout.JAVA_BYTE, 0, data.length);
            MemorySegment bytesWritten = writeArena.allocate(ValueLayout.JAVA_INT);

            boolean success = Kernel32.WriteFile(handleOf(inputWriteAddr), nativeBuf, data.length, bytesWritten, MemorySegment.NULL);
            if (!success) {
                int err = Kernel32.GetLastError();
                log.warn("WriteFile failed: error={}", err);
                return false;
            }
            int written = bytesWritten.get(ValueLayout.JAVA_INT, 0);
            // log.trace("WriteFile OK: requested={}, written={}", data.length, written);
            return true;
        }
    }

    /**
     * Write a string to the pseudo console input (UTF-8 encoded).
     */
    public boolean write(String text) {
        return write(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Resize the pseudo console.
     */
    public void resize(short cols, short rows) {
        if (closed || hPCAddr == 0) {
            return;
        }
        int hr = Kernel32.ResizePseudoConsole(handleOf(hPCAddr), cols, rows);
        if (hr != 0) {
            log.warn("ResizePseudoConsole failed: HRESULT={}", Integer.toHexString(hr));
        } else {
            log.debug("Resized to {}x{}", cols, rows);
        }
    }

    /**
     * Get the exit code of the process.
     * @return exit code, or STILL_ACTIVE (259) if still running
     */
    public int getProcessExitCode() {
        if (hProcessAddr == 0) {
            return -1;
        }
        try (Arena tempArena = Arena.ofConfined()) {
            MemorySegment exitCode = tempArena.allocate(ValueLayout.JAVA_INT);
            if (Kernel32.GetExitCodeProcess(handleOf(hProcessAddr), exitCode)) {
                return exitCode.get(ValueLayout.JAVA_INT, 0);
            }
            return -1;
        }
    }

    /**
     * Check if the child process is still running.
     */
    public boolean isRunning() {
        if (closed || hProcessAddr == 0) {
            return false;
        }
        int result = Kernel32.WaitForSingleObject(handleOf(hProcessAddr), 0);
        return result == Kernel32.WAIT_TIMEOUT;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        log.info("Closing ConPTY");

        // Order matters to avoid deadlock:
        // 1. Close pseudo console first - this signals the shell to exit
        if (hPCAddr != 0) {
            Kernel32.ClosePseudoConsole(handleOf(hPCAddr));
            hPCAddr = 0;
        }

        // 2. Close input pipe - signals EOF to shell
        if (inputWriteAddr != 0) {
            Kernel32.CloseHandle(handleOf(inputWriteAddr));
            inputWriteAddr = 0;
        }

        // 3. Now safe to close output pipe (ReadFile should have failed with broken pipe)
        if (outputReadAddr != 0) {
            Kernel32.CloseHandle(handleOf(outputReadAddr));
            outputReadAddr = 0;
        }

        // 4. Wait up to 1 second for process to exit gracefully, then terminate
        if (hProcessAddr != 0) {
            int waitResult = Kernel32.WaitForSingleObject(handleOf(hProcessAddr), 1000);
            if (waitResult == Kernel32.WAIT_TIMEOUT) {
                log.warn("Process did not exit within 1 second, terminating");
                Kernel32.TerminateProcess(handleOf(hProcessAddr), 1);
            } else {
                log.debug("Process exited gracefully");
            }
        }

        // 5. Close process/thread handles
        if (hThreadAddr != 0) {
            Kernel32.CloseHandle(handleOf(hThreadAddr));
            hThreadAddr = 0;
        }
        if (hProcessAddr != 0) {
            Kernel32.CloseHandle(handleOf(hProcessAddr));
            hProcessAddr = 0;
        }

        arena.close();
    }

    private void cleanupHandles(long inputRead, long inputWrite,
                                long outputRead, long outputWrite,
                                long hPC, long hProcess, long hThread) {
        if (inputRead != 0) {
            Kernel32.CloseHandle(handleOf(inputRead));
        }
        if (inputWrite != 0) {
            Kernel32.CloseHandle(handleOf(inputWrite));
        }
        if (outputRead != 0) {
            Kernel32.CloseHandle(handleOf(outputRead));
        }
        if (outputWrite != 0) {
            Kernel32.CloseHandle(handleOf(outputWrite));
        }
        if (hPC != 0) {
            Kernel32.ClosePseudoConsole(handleOf(hPC));
        }
        if (hThread != 0) {
            Kernel32.CloseHandle(handleOf(hThread));
        }
        if (hProcess != 0) {
            Kernel32.CloseHandle(handleOf(hProcess));
        }
    }

    private MemorySegment toWideString(String s) {
        // Convert to UTF-16LE with null terminator
        byte[] utf16 = s.getBytes(StandardCharsets.UTF_16LE);
        MemorySegment seg = arena.allocate(utf16.length + 2); // +2 for null terminator
        MemorySegment.copy(utf16, 0, seg, ValueLayout.JAVA_BYTE, 0, utf16.length);
        seg.set(ValueLayout.JAVA_SHORT, utf16.length, (short) 0); // null terminator
        return seg;
    }

    /**
     * Build a UTF-16LE, double-null-terminated environment block for CreateProcessW:
     * the full parent environment merged with {@code override} (override wins). The
     * block is "name=value\0name=value\0...\0" with a final extra NUL. Keys are kept
     * case-insensitively sorted (Windows convention).
     */
    private MemorySegment buildEnvBlock(Map<String, String> override) {
        Map<String, String> merged = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        merged.putAll(System.getenv());
        merged.putAll(override);

        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : merged.entrySet()) {
            sb.append(e.getKey()).append('=').append(e.getValue()).append('\0');
        }
        sb.append('\0'); // terminating NUL for the whole block

        byte[] utf16 = sb.toString().getBytes(StandardCharsets.UTF_16LE);
        MemorySegment seg = arena.allocate(utf16.length);
        MemorySegment.copy(utf16, 0, seg, ValueLayout.JAVA_BYTE, 0, utf16.length);
        return seg;
    }

    public static class ConPtyException extends Exception {
        public ConPtyException(String message) {
            super(message);
        }
    }
}
