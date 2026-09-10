package com.sodol.infra.windows;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * FFM bindings to Windows kernel32.dll.
 * Requires Java 22+ (FFM API is stable).
 *
 * Provides:
 * - ConPTY support (CreatePseudoConsole, etc.)
 * - Process management (CreateProcessW, TerminateProcess, etc.)
 * - Single-instance mutex (CreateMutexW)
 */
public final class Kernel32 {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup KERNEL32;

    // Struct layouts
    public static final StructLayout COORD = MemoryLayout.structLayout(
            ValueLayout.JAVA_SHORT.withName("X"),
            ValueLayout.JAVA_SHORT.withName("Y")
    );

    public static final StructLayout SECURITY_ATTRIBUTES = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("nLength"),
            MemoryLayout.paddingLayout(4), // alignment padding on x64
            ValueLayout.ADDRESS.withName("lpSecurityDescriptor"),
            ValueLayout.JAVA_INT.withName("bInheritHandle"),
            MemoryLayout.paddingLayout(4)  // trailing padding
    );

    // Method handles
    private static final MethodHandle createPipe;
    private static final MethodHandle createPseudoConsole;
    private static final MethodHandle closePseudoConsole;
    private static final MethodHandle resizePseudoConsole;
    private static final MethodHandle closeHandle;
    private static final MethodHandle readFile;
    private static final MethodHandle writeFile;
    private static final MethodHandle initializeProcThreadAttributeList;
    private static final MethodHandle updateProcThreadAttribute;
    private static final MethodHandle deleteProcThreadAttributeList;
    private static final MethodHandle createProcessW;
    private static final MethodHandle getLastError;
    private static final MethodHandle setEnvironmentVariableW;
    private static final MethodHandle getEnvironmentVariableW;
    private static final MethodHandle waitForSingleObject;
    private static final MethodHandle getExitCodeProcess;
    private static final MethodHandle getProcessId;
    private static final MethodHandle terminateProcess;
    private static final MethodHandle createMutexW;
    private static final MethodHandle openProcess;
    private static final MethodHandle readProcessMemory;
    private static final MethodHandle createFileW;
    private static final MethodHandle getFileSizeEx;

    // Constants
    public static final int ERROR_ALREADY_EXISTS = 183;
    public static final int PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE = 0x00020016;
    public static final int PROCESS_QUERY_INFORMATION = 0x0400;
    public static final int PROCESS_VM_READ = 0x0010;
    public static final int EXTENDED_STARTUPINFO_PRESENT = 0x00080000;
    public static final int CREATE_NO_WINDOW = 0x08000000;
    public static final int CREATE_UNICODE_ENVIRONMENT = 0x00000400;
    public static final int STARTF_USESTDHANDLES = 0x00000100;
    public static final long INVALID_HANDLE_VALUE = -1L;
    public static final int WAIT_TIMEOUT = 0x00000102;
    public static final int STILL_ACTIVE = 259;

    // CreateFileW constants
    public static final int GENERIC_READ = 0x80000000;
    public static final int FILE_SHARE_READ = 0x00000001;
    public static final int FILE_SHARE_WRITE = 0x00000002;
    public static final int FILE_SHARE_DELETE = 0x00000004;
    public static final int FILE_SHARE_ALL = FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE;
    public static final int OPEN_EXISTING = 3;
    public static final int FILE_ATTRIBUTE_NORMAL = 0x00000080;

    // Error codes
    public static final int ERROR_SHARING_VIOLATION = 32;
    public static final int ERROR_ACCESS_DENIED = 5;
    public static final int ERROR_FILE_NOT_FOUND = 2;
    public static final int ERROR_PATH_NOT_FOUND = 3;

    static {
        KERNEL32 = SymbolLookup.libraryLookup("kernel32", Arena.global());

        // BOOL CreatePipe(PHANDLE hReadPipe, PHANDLE hWritePipe, LPSECURITY_ATTRIBUTES lpPipeAttributes, DWORD nSize)
        createPipe = LINKER.downcallHandle(
                KERNEL32.find("CreatePipe").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,      // BOOL return
                        ValueLayout.ADDRESS,       // hReadPipe
                        ValueLayout.ADDRESS,       // hWritePipe
                        ValueLayout.ADDRESS,       // lpPipeAttributes
                        ValueLayout.JAVA_INT       // nSize
                )
        );

        // HRESULT CreatePseudoConsole(COORD size, HANDLE hInput, HANDLE hOutput, DWORD dwFlags, HPCON* phPC)
        createPseudoConsole = LINKER.downcallHandle(
                KERNEL32.find("CreatePseudoConsole").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,      // HRESULT
                        COORD,                     // size (by value!)
                        ValueLayout.ADDRESS,       // hInput
                        ValueLayout.ADDRESS,       // hOutput
                        ValueLayout.JAVA_INT,      // dwFlags
                        ValueLayout.ADDRESS        // phPC
                )
        );

        // void ClosePseudoConsole(HPCON hPC)
        closePseudoConsole = LINKER.downcallHandle(
                KERNEL32.find("ClosePseudoConsole").orElseThrow(),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)
        );

        // HRESULT ResizePseudoConsole(HPCON hPC, COORD size)
        resizePseudoConsole = LINKER.downcallHandle(
                KERNEL32.find("ResizePseudoConsole").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        COORD
                )
        );

        // BOOL CloseHandle(HANDLE hObject)
        closeHandle = LINKER.downcallHandle(
                KERNEL32.find("CloseHandle").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS)
        );

        // BOOL ReadFile(HANDLE hFile, LPVOID lpBuffer, DWORD nNumberOfBytesToRead, LPDWORD lpNumberOfBytesRead, LPOVERLAPPED lpOverlapped)
        readFile = LINKER.downcallHandle(
                KERNEL32.find("ReadFile").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS,
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS
                )
        );

        // BOOL WriteFile(HANDLE hFile, LPCVOID lpBuffer, DWORD nNumberOfBytesToWrite, LPDWORD lpNumberOfBytesWritten, LPOVERLAPPED lpOverlapped)
        writeFile = LINKER.downcallHandle(
                KERNEL32.find("WriteFile").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS,
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS
                )
        );

        // BOOL InitializeProcThreadAttributeList(LPPROC_THREAD_ATTRIBUTE_LIST lpAttributeList, DWORD dwAttributeCount, DWORD dwFlags, PSIZE_T lpSize)
        initializeProcThreadAttributeList = LINKER.downcallHandle(
                KERNEL32.find("InitializeProcThreadAttributeList").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.JAVA_INT,
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS
                )
        );

        // BOOL UpdateProcThreadAttribute(LPPROC_THREAD_ATTRIBUTE_LIST lpAttributeList, DWORD dwFlags, DWORD_PTR Attribute, PVOID lpValue, SIZE_T cbSize, PVOID lpPreviousValue, PSIZE_T lpReturnSize)
        updateProcThreadAttribute = LINKER.downcallHandle(
                KERNEL32.find("UpdateProcThreadAttribute").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.JAVA_INT,
                        ValueLayout.JAVA_LONG,
                        ValueLayout.ADDRESS,
                        ValueLayout.JAVA_LONG,
                        ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS
                )
        );

        // void DeleteProcThreadAttributeList(LPPROC_THREAD_ATTRIBUTE_LIST lpAttributeList)
        deleteProcThreadAttributeList = LINKER.downcallHandle(
                KERNEL32.find("DeleteProcThreadAttributeList").orElseThrow(),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)
        );

        // BOOL CreateProcessW(LPCWSTR lpApplicationName, LPWSTR lpCommandLine, ...)
        createProcessW = LINKER.downcallHandle(
                KERNEL32.find("CreateProcessW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,       // lpApplicationName
                        ValueLayout.ADDRESS,       // lpCommandLine
                        ValueLayout.ADDRESS,       // lpProcessAttributes
                        ValueLayout.ADDRESS,       // lpThreadAttributes
                        ValueLayout.JAVA_INT,      // bInheritHandles
                        ValueLayout.JAVA_INT,      // dwCreationFlags
                        ValueLayout.ADDRESS,       // lpEnvironment
                        ValueLayout.ADDRESS,       // lpCurrentDirectory
                        ValueLayout.ADDRESS,       // lpStartupInfo
                        ValueLayout.ADDRESS        // lpProcessInformation
                )
        );

        // DWORD GetLastError()
        getLastError = LINKER.downcallHandle(
                KERNEL32.find("GetLastError").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_INT)
        );

        // BOOL SetEnvironmentVariableW(LPCWSTR lpName, LPCWSTR lpValue)
        setEnvironmentVariableW = LINKER.downcallHandle(
                KERNEL32.find("SetEnvironmentVariableW").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS)
        );

        // DWORD GetEnvironmentVariableW(LPCWSTR lpName, LPWSTR lpBuffer, DWORD nSize)
        getEnvironmentVariableW = LINKER.downcallHandle(
                KERNEL32.find("GetEnvironmentVariableW").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT)
        );

        // DWORD WaitForSingleObject(HANDLE hHandle, DWORD dwMilliseconds)
        waitForSingleObject = LINKER.downcallHandle(
                KERNEL32.find("WaitForSingleObject").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.JAVA_INT
                )
        );

        // BOOL GetExitCodeProcess(HANDLE hProcess, LPDWORD lpExitCode)
        getExitCodeProcess = LINKER.downcallHandle(
                KERNEL32.find("GetExitCodeProcess").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.ADDRESS
                )
        );

        // DWORD GetProcessId(HANDLE Process)
        getProcessId = LINKER.downcallHandle(
                KERNEL32.find("GetProcessId").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS
                )
        );

        // BOOL TerminateProcess(HANDLE hProcess, UINT uExitCode)
        terminateProcess = LINKER.downcallHandle(
                KERNEL32.find("TerminateProcess").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,
                        ValueLayout.ADDRESS,
                        ValueLayout.JAVA_INT
                )
        );

        // HANDLE CreateMutexW(LPSECURITY_ATTRIBUTES, BOOL bInitialOwner, LPCWSTR lpName)
        // Uses captureCallState to properly capture GetLastError (JVM resets it otherwise)
        createMutexW = LINKER.downcallHandle(
                KERNEL32.find("CreateMutexW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HANDLE return
                        ValueLayout.ADDRESS,    // lpMutexAttributes
                        ValueLayout.JAVA_INT,   // bInitialOwner
                        ValueLayout.ADDRESS     // lpName
                ),
                Linker.Option.captureCallState("GetLastError")
        );

        // HANDLE OpenProcess(DWORD dwDesiredAccess, BOOL bInheritHandle, DWORD dwProcessId)
        openProcess = LINKER.downcallHandle(
                KERNEL32.find("OpenProcess").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HANDLE return
                        ValueLayout.JAVA_INT,   // dwDesiredAccess
                        ValueLayout.JAVA_INT,   // bInheritHandle
                        ValueLayout.JAVA_INT    // dwProcessId
                )
        );

        // BOOL ReadProcessMemory(HANDLE hProcess, LPCVOID lpBaseAddress, LPVOID lpBuffer, SIZE_T nSize, SIZE_T* lpNumberOfBytesRead)
        readProcessMemory = LINKER.downcallHandle(
                KERNEL32.find("ReadProcessMemory").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hProcess
                        ValueLayout.JAVA_LONG,  // lpBaseAddress (pointer as long)
                        ValueLayout.ADDRESS,    // lpBuffer
                        ValueLayout.JAVA_LONG,  // nSize
                        ValueLayout.ADDRESS     // lpNumberOfBytesRead
                )
        );

        // HANDLE CreateFileW(LPCWSTR lpFileName, DWORD dwDesiredAccess, DWORD dwShareMode,
        //                    LPSECURITY_ATTRIBUTES lpSecurityAttributes, DWORD dwCreationDisposition,
        //                    DWORD dwFlagsAndAttributes, HANDLE hTemplateFile)
        createFileW = LINKER.downcallHandle(
                KERNEL32.find("CreateFileW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HANDLE return
                        ValueLayout.ADDRESS,    // lpFileName
                        ValueLayout.JAVA_INT,   // dwDesiredAccess
                        ValueLayout.JAVA_INT,   // dwShareMode
                        ValueLayout.ADDRESS,    // lpSecurityAttributes
                        ValueLayout.JAVA_INT,   // dwCreationDisposition
                        ValueLayout.JAVA_INT,   // dwFlagsAndAttributes
                        ValueLayout.ADDRESS     // hTemplateFile
                )
        );

        // BOOL GetFileSizeEx(HANDLE hFile, PLARGE_INTEGER lpFileSize)
        getFileSizeEx = LINKER.downcallHandle(
                KERNEL32.find("GetFileSizeEx").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hFile
                        ValueLayout.ADDRESS     // lpFileSize (pointer to LARGE_INTEGER / int64)
                )
        );
    }

    private Kernel32() {}

    // --- Wrapper Methods ---

    public static boolean CreatePipe(MemorySegment hReadPipe, MemorySegment hWritePipe,
                                     MemorySegment lpPipeAttributes, int nSize) {
        try {
            int result = (int) createPipe.invokeExact(hReadPipe, hWritePipe, lpPipeAttributes, nSize);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("CreatePipe failed", t);
        }
    }

    public static int CreatePseudoConsole(short cols, short rows,
                                          MemorySegment hInput, MemorySegment hOutput,
                                          int dwFlags, MemorySegment phPC) {
        try {
            // COORD is passed by value - we need to create it on stack
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment coord = arena.allocate(COORD);
                coord.set(ValueLayout.JAVA_SHORT, 0, cols);
                coord.set(ValueLayout.JAVA_SHORT, 2, rows);
                return (int) createPseudoConsole.invokeExact(coord, hInput, hOutput, dwFlags, phPC);
            }
        } catch (Throwable t) {
            throw new RuntimeException("CreatePseudoConsole failed", t);
        }
    }

    public static void ClosePseudoConsole(MemorySegment hPC) {
        try {
            closePseudoConsole.invokeExact(hPC);
        } catch (Throwable t) {
            throw new RuntimeException("ClosePseudoConsole failed", t);
        }
    }

    public static int ResizePseudoConsole(MemorySegment hPC, short cols, short rows) {
        try {
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment coord = arena.allocate(COORD);
                coord.set(ValueLayout.JAVA_SHORT, 0, cols);
                coord.set(ValueLayout.JAVA_SHORT, 2, rows);
                return (int) resizePseudoConsole.invokeExact(hPC, coord);
            }
        } catch (Throwable t) {
            throw new RuntimeException("ResizePseudoConsole failed", t);
        }
    }

    public static boolean CloseHandle(MemorySegment hObject) {
        try {
            int result = (int) closeHandle.invokeExact(hObject);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("CloseHandle failed", t);
        }
    }

    public static boolean ReadFile(MemorySegment hFile, MemorySegment lpBuffer, int nNumberOfBytesToRead,
                                   MemorySegment lpNumberOfBytesRead, MemorySegment lpOverlapped) {
        try {
            int result = (int) readFile.invokeExact(hFile, lpBuffer, nNumberOfBytesToRead, lpNumberOfBytesRead, lpOverlapped);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("ReadFile failed", t);
        }
    }

    public static boolean WriteFile(MemorySegment hFile, MemorySegment lpBuffer, int nNumberOfBytesToWrite,
                                    MemorySegment lpNumberOfBytesWritten, MemorySegment lpOverlapped) {
        try {
            int result = (int) writeFile.invokeExact(hFile, lpBuffer, nNumberOfBytesToWrite, lpNumberOfBytesWritten, lpOverlapped);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("WriteFile failed", t);
        }
    }

    public static boolean InitializeProcThreadAttributeList(MemorySegment lpAttributeList, int dwAttributeCount,
                                                            int dwFlags, MemorySegment lpSize) {
        try {
            int result = (int) initializeProcThreadAttributeList.invokeExact(lpAttributeList, dwAttributeCount, dwFlags, lpSize);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("InitializeProcThreadAttributeList failed", t);
        }
    }

    public static boolean UpdateProcThreadAttribute(MemorySegment lpAttributeList, int dwFlags, long attribute,
                                                    MemorySegment lpValue, long cbSize,
                                                    MemorySegment lpPreviousValue, MemorySegment lpReturnSize) {
        try {
            int result = (int) updateProcThreadAttribute.invokeExact(lpAttributeList, dwFlags, attribute,
                    lpValue, cbSize, lpPreviousValue, lpReturnSize);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("UpdateProcThreadAttribute failed", t);
        }
    }

    public static void DeleteProcThreadAttributeList(MemorySegment lpAttributeList) {
        try {
            deleteProcThreadAttributeList.invokeExact(lpAttributeList);
        } catch (Throwable t) {
            throw new RuntimeException("DeleteProcThreadAttributeList failed", t);
        }
    }

    public static boolean CreateProcessW(MemorySegment lpApplicationName, MemorySegment lpCommandLine,
                                         MemorySegment lpProcessAttributes, MemorySegment lpThreadAttributes,
                                         int bInheritHandles, int dwCreationFlags,
                                         MemorySegment lpEnvironment, MemorySegment lpCurrentDirectory,
                                         MemorySegment lpStartupInfo, MemorySegment lpProcessInformation) {
        try {
            int result = (int) createProcessW.invokeExact(lpApplicationName, lpCommandLine,
                    lpProcessAttributes, lpThreadAttributes, bInheritHandles, dwCreationFlags,
                    lpEnvironment, lpCurrentDirectory, lpStartupInfo, lpProcessInformation);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("CreateProcessW failed", t);
        }
    }

    public static int GetLastError() {
        try {
            return (int) getLastError.invokeExact();
        } catch (Throwable t) {
            throw new RuntimeException("GetLastError failed", t);
        }
    }

    public static int WaitForSingleObject(MemorySegment hHandle, int dwMilliseconds) {
        try {
            return (int) waitForSingleObject.invokeExact(hHandle, dwMilliseconds);
        } catch (Throwable t) {
            throw new RuntimeException("WaitForSingleObject failed", t);
        }
    }

    public static boolean GetExitCodeProcess(MemorySegment hProcess, MemorySegment lpExitCode) {
        try {
            int result = (int) getExitCodeProcess.invokeExact(hProcess, lpExitCode);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("GetExitCodeProcess failed", t);
        }
    }

    public static int GetProcessId(MemorySegment hProcess) {
        try {
            return (int) getProcessId.invokeExact(hProcess);
        } catch (Throwable t) {
            throw new RuntimeException("GetProcessId failed", t);
        }
    }

    public static boolean TerminateProcess(MemorySegment hProcess, int uExitCode) {
        try {
            int result = (int) terminateProcess.invokeExact(hProcess, uExitCode);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("TerminateProcess failed", t);
        }
    }

    /**
     * Open a process handle with specified access rights.
     * @param dwDesiredAccess Access rights (e.g., PROCESS_QUERY_INFORMATION | PROCESS_VM_READ)
     * @param bInheritHandle Whether handle is inheritable
     * @param dwProcessId Process ID
     * @return Process handle, or NULL segment if failed
     */
    public static MemorySegment OpenProcess(int dwDesiredAccess, boolean bInheritHandle, int dwProcessId) {
        try {
            return (MemorySegment) openProcess.invokeExact(dwDesiredAccess, bInheritHandle ? 1 : 0, dwProcessId);
        } catch (Throwable t) {
            throw new RuntimeException("OpenProcess failed", t);
        }
    }

    /**
     * Read memory from another process.
     * @param hProcess Process handle (from OpenProcess)
     * @param lpBaseAddress Address in target process to read from
     * @param lpBuffer Buffer to receive data
     * @param nSize Number of bytes to read
     * @param lpNumberOfBytesRead Optional, receives actual bytes read (can be NULL)
     * @return true if successful
     */
    public static boolean ReadProcessMemory(MemorySegment hProcess, long lpBaseAddress,
                                            MemorySegment lpBuffer, long nSize,
                                            MemorySegment lpNumberOfBytesRead) {
        try {
            int result = (int) readProcessMemory.invokeExact(hProcess, lpBaseAddress, lpBuffer, nSize, lpNumberOfBytesRead);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("ReadProcessMemory failed", t);
        }
    }

    // --- File Access Methods (shared read mode) ---

    /**
     * Open a file with specified access and sharing modes.
     * Use FILE_SHARE_ALL (FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE)
     * to read without blocking other processes.
     *
     * @param arena     Arena for allocating the filename string
     * @param path      File path (will be converted to wide string)
     * @param access    Access mode (e.g., GENERIC_READ)
     * @param shareMode Share mode (e.g., FILE_SHARE_ALL)
     * @return File handle, or null segment if failed (check GetLastError)
     */
    public static MemorySegment CreateFileW(Arena arena, String path, int access, int shareMode) {
        // Convert path to UTF-16LE null-terminated string
        byte[] bytes = path.getBytes(StandardCharsets.UTF_16LE);
        MemorySegment pathSegment = arena.allocate(bytes.length + 2);
        pathSegment.copyFrom(MemorySegment.ofArray(bytes));

        try {
            return (MemorySegment) createFileW.invokeExact(
                    pathSegment,
                    access,
                    shareMode,
                    MemorySegment.NULL,     // No security attributes
                    OPEN_EXISTING,
                    FILE_ATTRIBUTE_NORMAL,
                    MemorySegment.NULL      // No template file
            );
        } catch (Throwable t) {
            throw new RuntimeException("CreateFileW failed", t);
        }
    }

    /**
     * Get file size using GetFileSizeEx.
     *
     * @param hFile File handle from CreateFileW
     * @param arena Arena for allocating the size output
     * @return File size in bytes, or -1 on error
     */
    public static long GetFileSizeEx(MemorySegment hFile, Arena arena) {
        MemorySegment sizePtr = arena.allocate(ValueLayout.JAVA_LONG);

        try {
            int result = (int) getFileSizeEx.invokeExact(hFile, sizePtr);
            if (result == 0) {
                return -1;
            }
            return sizePtr.get(ValueLayout.JAVA_LONG, 0);
        } catch (Throwable t) {
            throw new RuntimeException("GetFileSizeEx failed", t);
        }
    }

    // --- Mutex Methods (for single-instance enforcement) ---

    /**
     * Try to acquire a named mutex for single-instance enforcement.
     * Use "Global\\AppName" prefix for system-wide mutex.
     *
     * @param arena Arena to allocate string in (should outlive the mutex)
     * @param name  Mutex name (e.g., "Global\\FreewayApp")
     * @return Handle to mutex if acquired, null if another instance holds it
     */
    // Layout for capturing GetLastError via captureCallState
    private static final StructLayout CAPTURE_STATE_LAYOUT = Linker.Option.captureStateLayout();
    private static final java.lang.invoke.VarHandle LAST_ERROR_HANDLE =
            CAPTURE_STATE_LAYOUT.varHandle(MemoryLayout.PathElement.groupElement("GetLastError"));

    public static MemorySegment TryAcquireMutex(Arena arena, String name) {
        log.debug("TryAcquireMutex: name={}", name);

        // Allocate UTF-16LE null-terminated string
        byte[] bytes = name.getBytes(StandardCharsets.UTF_16LE);
        MemorySegment nameSegment = arena.allocate(bytes.length + 2);
        nameSegment.copyFrom(MemorySegment.ofArray(bytes));

        try {
            // Allocate state segment to capture GetLastError (must be first argument)
            MemorySegment capturedState = arena.allocate(CAPTURE_STATE_LAYOUT);

            MemorySegment handle = (MemorySegment) createMutexW.invokeExact(
                    capturedState,       // Captured state (first arg with captureCallState)
                    MemorySegment.NULL,  // No security attributes
                    0,                   // bInitialOwner = FALSE (recommended for single-instance)
                    nameSegment
            );

            // Extract GetLastError from captured state
            int lastError = (int) LAST_ERROR_HANDLE.get(capturedState, 0L);
            log.debug("CreateMutexW returned handle=0x{}, lastError={}",
                    Long.toHexString(handle.address()), lastError);

            if (lastError == ERROR_ALREADY_EXISTS) {
                // Mutex exists - another instance is running
                log.debug("Mutex already exists (ERROR_ALREADY_EXISTS={})", ERROR_ALREADY_EXISTS);
                if (handle.address() != 0) {
                    CloseHandle(handle);
                }
                return null;
            }

            if (handle.address() == 0) {
                log.warn("CreateMutexW returned NULL handle, lastError={}", lastError);
                return null;
            }

            log.debug("Mutex acquired successfully");
            return handle;
        } catch (Throwable t) {
            throw new RuntimeException("CreateMutexW failed", t);
        }
    }

    // --- Process environment (the live Win32 block; System.getenv() is a startup snapshot) ---

    /** Set or, with a null value, delete a variable in this process's Win32 environment block. */
    public static boolean SetEnvironmentVariable(String name, String value) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment nameSeg = arena.allocateFrom(name, StandardCharsets.UTF_16LE);
            MemorySegment valueSeg = value == null ? MemorySegment.NULL : arena.allocateFrom(value, StandardCharsets.UTF_16LE);
            int result = (int) setEnvironmentVariableW.invokeExact(nameSeg, valueSeg);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("SetEnvironmentVariableW failed", t);
        }
    }

    /** Read a variable from this process's Win32 environment block; null when unset. */
    public static String GetEnvironmentVariable(String name) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment nameSeg = arena.allocateFrom(name, StandardCharsets.UTF_16LE);
            int capacity = 32 * 1024;
            MemorySegment buffer = arena.allocate((long) capacity * 2);
            int length = (int) getEnvironmentVariableW.invokeExact(nameSeg, buffer, capacity);
            if (length <= 0 || length >= capacity) return null;
            return buffer.getString(0, StandardCharsets.UTF_16LE);
        } catch (Throwable t) {
            throw new RuntimeException("GetEnvironmentVariableW failed", t);
        }
    }

    // --- Helper for STARTUPINFOEXW ---

    // STARTUPINFOW size on x64: 104 bytes
    // STARTUPINFOEXW size on x64: 112 bytes (adds lpAttributeList pointer)
    public static final int STARTUPINFOW_SIZE = 104;
    public static final int STARTUPINFOEXW_SIZE = 112;

    // Offsets in STARTUPINFOW
    public static final int SI_CB_OFFSET = 0;
    public static final int SI_DWFLAGS_OFFSET = 60;
    public static final int SI_HSTDINPUT_OFFSET = 80;
    public static final int SI_HSTDOUTPUT_OFFSET = 88;
    public static final int SI_HSTDERROR_OFFSET = 96;

    // PROCESS_INFORMATION size: 24 bytes on x64
    public static final int PROCESS_INFORMATION_SIZE = 24;
    public static final int PI_HPROCESS_OFFSET = 0;
    public static final int PI_HTHREAD_OFFSET = 8;
}
