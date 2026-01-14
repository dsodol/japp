package com.sodol.infra.windows;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * FFM bindings to Windows shell32.dll.
 * Requires Java 22+ (FFM API is stable).
 *
 * Provides SHFileOperation for fast recursive directory deletion.
 */
public final class Shell32 {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup SHELL32;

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

    private static final MethodHandle shFileOperationW;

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
}
