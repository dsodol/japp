package com.sodol.infra.windows;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;

/**
 * FFM bindings to Windows gdi32.dll for graphics device interface operations.
 * Requires Java 22+ (FFM API is stable).
 *
 * Used for creating device contexts and DIB sections for layered windows.
 */
public final class GDI32 {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final SymbolLookup GDI32_LIB;

    // DIB usage flags
    public static final int DIB_RGB_COLORS = 0;

    // Compression types
    public static final int BI_RGB = 0;

    // BITMAPINFOHEADER layout (40 bytes)
    public static final StructLayout BITMAPINFOHEADER = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("biSize"),           // 0: size of structure (40)
            ValueLayout.JAVA_INT.withName("biWidth"),          // 4: width in pixels
            ValueLayout.JAVA_INT.withName("biHeight"),         // 8: height (negative = top-down)
            ValueLayout.JAVA_SHORT.withName("biPlanes"),       // 12: must be 1
            ValueLayout.JAVA_SHORT.withName("biBitCount"),     // 14: bits per pixel (32 for ARGB)
            ValueLayout.JAVA_INT.withName("biCompression"),    // 16: compression type
            ValueLayout.JAVA_INT.withName("biSizeImage"),      // 20: image size (0 for BI_RGB)
            ValueLayout.JAVA_INT.withName("biXPelsPerMeter"),  // 24: horizontal resolution
            ValueLayout.JAVA_INT.withName("biYPelsPerMeter"),  // 28: vertical resolution
            ValueLayout.JAVA_INT.withName("biClrUsed"),        // 32: colors used
            ValueLayout.JAVA_INT.withName("biClrImportant")    // 36: important colors
    );

    // Field offsets for BITMAPINFOHEADER
    private static final long OFF_biSize = 0;
    private static final long OFF_biWidth = 4;
    private static final long OFF_biHeight = 8;
    private static final long OFF_biPlanes = 12;
    private static final long OFF_biBitCount = 14;
    private static final long OFF_biCompression = 16;
    private static final long OFF_biSizeImage = 20;
    private static final long OFF_biXPelsPerMeter = 24;
    private static final long OFF_biYPelsPerMeter = 28;
    private static final long OFF_biClrUsed = 32;
    private static final long OFF_biClrImportant = 36;

    // Method handles
    private static final MethodHandle createCompatibleDC;
    private static final MethodHandle createDIBSection;
    private static final MethodHandle selectObject;
    private static final MethodHandle deleteDC;
    private static final MethodHandle deleteObject;

    static {
        GDI32_LIB = SymbolLookup.libraryLookup("gdi32", Arena.global());

        // HDC CreateCompatibleDC(HDC hdc)
        createCompatibleDC = LINKER.downcallHandle(
                GDI32_LIB.find("CreateCompatibleDC").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HDC return
                        ValueLayout.ADDRESS     // hdc (NULL for screen)
                )
        );

        // HBITMAP CreateDIBSection(HDC hdc, const BITMAPINFO *pbmi, UINT usage,
        //                          void **ppvBits, HANDLE hSection, DWORD offset)
        createDIBSection = LINKER.downcallHandle(
                GDI32_LIB.find("CreateDIBSection").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HBITMAP return
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.ADDRESS,    // pbmi (BITMAPINFO*)
                        ValueLayout.JAVA_INT,   // usage
                        ValueLayout.ADDRESS,    // ppvBits (void**)
                        ValueLayout.ADDRESS,    // hSection (NULL)
                        ValueLayout.JAVA_INT    // offset (0)
                )
        );

        // HGDIOBJ SelectObject(HDC hdc, HGDIOBJ h)
        selectObject = LINKER.downcallHandle(
                GDI32_LIB.find("SelectObject").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HGDIOBJ return (previous object)
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.ADDRESS     // h (object to select)
                )
        );

        // BOOL DeleteDC(HDC hdc)
        deleteDC = LINKER.downcallHandle(
                GDI32_LIB.find("DeleteDC").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // hdc
                )
        );

        // BOOL DeleteObject(HGDIOBJ ho)
        deleteObject = LINKER.downcallHandle(
                GDI32_LIB.find("DeleteObject").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS     // ho
                )
        );
    }

    private GDI32() {}

    /**
     * Create a memory device context compatible with the screen.
     *
     * @return HDC handle, or NULL segment on failure
     */
    public static MemorySegment CreateCompatibleDC() {
        try {
            return (MemorySegment) createCompatibleDC.invokeExact(MemorySegment.NULL);
        } catch (Throwable t) {
            throw new RuntimeException("CreateCompatibleDC failed", t);
        }
    }

    /**
     * Create a 32-bit ARGB DIB section.
     *
     * @param hdc    Device context (can be NULL for screen-compatible)
     * @param width  Bitmap width in pixels
     * @param height Bitmap height in pixels (positive = bottom-up, negative = top-down)
     * @param arena  Arena for allocating the BITMAPINFOHEADER and ppvBits pointer
     * @return DIBSectionResult containing bitmap handle and pixel data pointer,
     *         or null on failure
     */
    public static DIBSectionResult CreateDIBSection(MemorySegment hdc, int width, int height, Arena arena) {
        // Allocate BITMAPINFOHEADER (for 32-bit, no color table needed)
        MemorySegment bmi = arena.allocate(BITMAPINFOHEADER);
        bmi.set(ValueLayout.JAVA_INT, OFF_biSize, 40);
        bmi.set(ValueLayout.JAVA_INT, OFF_biWidth, width);
        bmi.set(ValueLayout.JAVA_INT, OFF_biHeight, height);  // negative for top-down
        bmi.set(ValueLayout.JAVA_SHORT, OFF_biPlanes, (short) 1);
        bmi.set(ValueLayout.JAVA_SHORT, OFF_biBitCount, (short) 32);
        bmi.set(ValueLayout.JAVA_INT, OFF_biCompression, BI_RGB);
        bmi.set(ValueLayout.JAVA_INT, OFF_biSizeImage, 0);
        bmi.set(ValueLayout.JAVA_INT, OFF_biXPelsPerMeter, 0);
        bmi.set(ValueLayout.JAVA_INT, OFF_biYPelsPerMeter, 0);
        bmi.set(ValueLayout.JAVA_INT, OFF_biClrUsed, 0);
        bmi.set(ValueLayout.JAVA_INT, OFF_biClrImportant, 0);

        // Allocate pointer for ppvBits output
        MemorySegment ppvBits = arena.allocate(ValueLayout.ADDRESS);

        try {
            MemorySegment bitmap = (MemorySegment) createDIBSection.invokeExact(
                    hdc,
                    bmi,
                    DIB_RGB_COLORS,
                    ppvBits,
                    MemorySegment.NULL,  // hSection
                    0                     // offset
            );

            if (bitmap.address() == 0) {
                return null;
            }

            // Get the pixel data pointer from ppvBits
            MemorySegment pixelsPtr = ppvBits.get(ValueLayout.ADDRESS, 0);

            // Calculate pixel buffer size and reinterpret
            int absHeight = Math.abs(height);
            long pixelBufferSize = (long) width * absHeight * 4;  // 4 bytes per pixel (BGRA)
            MemorySegment pixels = pixelsPtr.reinterpret(pixelBufferSize);

            return new DIBSectionResult(bitmap, pixels);
        } catch (Throwable t) {
            throw new RuntimeException("CreateDIBSection failed", t);
        }
    }

    /**
     * Select an object into a device context.
     *
     * @param hdc    Device context handle
     * @param object GDI object to select (bitmap, pen, brush, etc.)
     * @return Previous object, or NULL on failure
     */
    public static MemorySegment SelectObject(MemorySegment hdc, MemorySegment object) {
        try {
            return (MemorySegment) selectObject.invokeExact(hdc, object);
        } catch (Throwable t) {
            throw new RuntimeException("SelectObject failed", t);
        }
    }

    /**
     * Delete a device context.
     *
     * @param hdc Device context to delete
     * @return true if successful
     */
    public static boolean DeleteDC(MemorySegment hdc) {
        try {
            int result = (int) deleteDC.invokeExact(hdc);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("DeleteDC failed", t);
        }
    }

    /**
     * Delete a GDI object.
     *
     * @param object GDI object to delete
     * @return true if successful
     */
    public static boolean DeleteObject(MemorySegment object) {
        try {
            int result = (int) deleteObject.invokeExact(object);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("DeleteObject failed", t);
        }
    }

    /**
     * Result from CreateDIBSection containing bitmap handle and pixel data pointer.
     */
    public record DIBSectionResult(MemorySegment bitmap, MemorySegment pixels) {}
}
