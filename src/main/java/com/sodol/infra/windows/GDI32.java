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

    // GetDeviceCaps indices
    public static final int LOGPIXELSX = 88;  // Horizontal DPI
    public static final int LOGPIXELSY = 90;  // Vertical DPI

    // Stock object constants for GetStockObject
    public static final int NULL_BRUSH = 5;
    public static final int NULL_PEN = 8;
    public static final int DC_BRUSH = 18;
    public static final int DC_PEN = 19;

    // Pen style constants for CreatePen
    public static final int PS_SOLID = 0;

    // SetDCPenColor special value
    public static final int CLR_INVALID = 0xFFFFFFFF;

    // Compression types
    public static final int BI_RGB = 0;

    // GetCharacterPlacement flags
    public static final int GCP_USEKERNING = 0x0008;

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

    // SIZE struct layout: { LONG cx; LONG cy; } = 8 bytes
    public static final StructLayout SIZE = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("cx"),
            ValueLayout.JAVA_INT.withName("cy")
    );

    // GCP_RESULTSW struct layout (64 bytes on 64-bit Windows)
    public static final StructLayout GCP_RESULTSW = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("lStructSize"),   // 0
            MemoryLayout.paddingLayout(4),                   // 4: padding for pointer alignment
            ValueLayout.ADDRESS.withName("lpOutString"),     // 8
            ValueLayout.ADDRESS.withName("lpOrder"),         // 16
            ValueLayout.ADDRESS.withName("lpDx"),            // 24
            ValueLayout.ADDRESS.withName("lpCaretPos"),      // 32
            ValueLayout.ADDRESS.withName("lpClass"),         // 40
            ValueLayout.ADDRESS.withName("lpGlyphs"),        // 48
            ValueLayout.JAVA_INT.withName("nGlyphs"),        // 56
            ValueLayout.JAVA_INT.withName("nMaxFit")         // 60
    );

    // GCP_RESULTSW field offsets
    private static final long OFF_GCP_lStructSize = 0;
    private static final long OFF_GCP_lpDx = 24;
    private static final long OFF_GCP_nGlyphs = 56;

    // TEXTMETRICW struct layout (60 bytes)
    // Used for font metrics: height, ascent, descent, etc.
    public static final StructLayout TEXTMETRICW = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("tmHeight"),           // 0
            ValueLayout.JAVA_INT.withName("tmAscent"),           // 4
            ValueLayout.JAVA_INT.withName("tmDescent"),          // 8
            ValueLayout.JAVA_INT.withName("tmInternalLeading"),  // 12
            ValueLayout.JAVA_INT.withName("tmExternalLeading"),  // 16
            ValueLayout.JAVA_INT.withName("tmAveCharWidth"),     // 20
            ValueLayout.JAVA_INT.withName("tmMaxCharWidth"),     // 24
            ValueLayout.JAVA_INT.withName("tmWeight"),           // 28
            ValueLayout.JAVA_INT.withName("tmOverhang"),         // 32
            ValueLayout.JAVA_INT.withName("tmDigitizedAspectX"), // 36
            ValueLayout.JAVA_INT.withName("tmDigitizedAspectY"), // 40
            ValueLayout.JAVA_CHAR.withName("tmFirstChar"),       // 44
            ValueLayout.JAVA_CHAR.withName("tmLastChar"),        // 46
            ValueLayout.JAVA_CHAR.withName("tmDefaultChar"),     // 48
            ValueLayout.JAVA_CHAR.withName("tmBreakChar"),       // 50
            ValueLayout.JAVA_BYTE.withName("tmItalic"),          // 52
            ValueLayout.JAVA_BYTE.withName("tmUnderlined"),      // 53
            ValueLayout.JAVA_BYTE.withName("tmStruckOut"),       // 54
            ValueLayout.JAVA_BYTE.withName("tmPitchAndFamily"),  // 55
            ValueLayout.JAVA_BYTE.withName("tmCharSet"),         // 56
            MemoryLayout.paddingLayout(3)                         // 57-59: padding to 60 bytes
    );

    // TEXTMETRICW field offsets
    private static final long OFF_TM_tmHeight = 0;
    private static final long OFF_TM_tmAscent = 4;
    private static final long OFF_TM_tmDescent = 8;
    private static final long OFF_TM_tmInternalLeading = 12;
    private static final long OFF_TM_tmExternalLeading = 16;
    private static final long OFF_TM_tmAveCharWidth = 20;
    private static final long OFF_TM_tmMaxCharWidth = 24;
    private static final long OFF_TM_tmWeight = 28;
    private static final long OFF_TM_tmOverhang = 32;
    private static final long OFF_TM_tmDigitizedAspectX = 36;
    private static final long OFF_TM_tmDigitizedAspectY = 40;
    private static final long OFF_TM_tmFirstChar = 44;       // WCHAR
    private static final long OFF_TM_tmLastChar = 46;        // WCHAR
    private static final long OFF_TM_tmDefaultChar = 48;     // WCHAR
    private static final long OFF_TM_tmBreakChar = 50;       // WCHAR
    private static final long OFF_TM_tmItalic = 52;          // BYTE
    private static final long OFF_TM_tmUnderlined = 53;      // BYTE
    private static final long OFF_TM_tmStruckOut = 54;       // BYTE
    private static final long OFF_TM_tmPitchAndFamily = 55;  // BYTE
    private static final long OFF_TM_tmCharSet = 56;         // BYTE

    // Font weight constants for CreateFontW
    public static final int FW_DONTCARE = 0;
    public static final int FW_THIN = 100;
    public static final int FW_EXTRALIGHT = 200;
    public static final int FW_LIGHT = 300;
    public static final int FW_NORMAL = 400;
    public static final int FW_MEDIUM = 500;
    public static final int FW_SEMIBOLD = 600;
    public static final int FW_BOLD = 700;
    public static final int FW_EXTRABOLD = 800;
    public static final int FW_HEAVY = 900;

    // Charset constants for CreateFontW
    public static final int DEFAULT_CHARSET = 1;

    // Output precision for CreateFontW
    public static final int OUT_DEFAULT_PRECIS = 0;
    public static final int OUT_TT_PRECIS = 4;  // Prefer TrueType

    // Clip precision for CreateFontW
    public static final int CLIP_DEFAULT_PRECIS = 0;

    // Font quality for CreateFontW
    public static final int DEFAULT_QUALITY = 0;
    public static final int CLEARTYPE_QUALITY = 5;

    // Pitch and family for CreateFontW
    public static final int DEFAULT_PITCH = 0;
    public static final int FIXED_PITCH = 1;
    public static final int FF_DONTCARE = 0;

    // Background mode for SetBkMode
    public static final int TRANSPARENT = 1;
    public static final int OPAQUE = 2;

    // Method handles
    private static final MethodHandle createCompatibleDC;
    private static final MethodHandle createDIBSection;
    private static final MethodHandle createFontW;
    private static final MethodHandle selectObject;
    private static final MethodHandle deleteDC;
    private static final MethodHandle deleteObject;
    private static final MethodHandle extTextOutW;
    private static final MethodHandle getTextExtentPoint32W;
    private static final MethodHandle getGlyphIndicesW;
    private static final MethodHandle getDeviceCaps;
    private static final MethodHandle moveToEx;
    private static final MethodHandle lineTo;
    private static final MethodHandle getStockObject;
    private static final MethodHandle setDCPenColor;
    private static final MethodHandle setDCBrushColor;
    private static final MethodHandle setTextColor;
    private static final MethodHandle rectangle;
    private static final MethodHandle getCharacterPlacementW;
    private static final MethodHandle getTextMetricsW;
    private static final MethodHandle setBkMode;
    private static final MethodHandle createPen;
    private static final MethodHandle getObjectW;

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

        // HFONT CreateFontW(int cHeight, int cWidth, int cEscapement, int cOrientation,
        //                   int cWeight, DWORD bItalic, DWORD bUnderline, DWORD bStrikeOut,
        //                   DWORD iCharSet, DWORD iOutPrecision, DWORD iClipPrecision,
        //                   DWORD iQuality, DWORD iPitchAndFamily, LPCWSTR pszFaceName)
        createFontW = LINKER.downcallHandle(
                GDI32_LIB.find("CreateFontW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HFONT return
                        ValueLayout.JAVA_INT,   // cHeight
                        ValueLayout.JAVA_INT,   // cWidth
                        ValueLayout.JAVA_INT,   // cEscapement
                        ValueLayout.JAVA_INT,   // cOrientation
                        ValueLayout.JAVA_INT,   // cWeight
                        ValueLayout.JAVA_INT,   // bItalic
                        ValueLayout.JAVA_INT,   // bUnderline
                        ValueLayout.JAVA_INT,   // bStrikeOut
                        ValueLayout.JAVA_INT,   // iCharSet
                        ValueLayout.JAVA_INT,   // iOutPrecision
                        ValueLayout.JAVA_INT,   // iClipPrecision
                        ValueLayout.JAVA_INT,   // iQuality
                        ValueLayout.JAVA_INT,   // iPitchAndFamily
                        ValueLayout.ADDRESS     // pszFaceName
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

        // BOOL ExtTextOutW(HDC hdc, int x, int y, UINT options, const RECT* lprect,
        //                  LPCWSTR lpString, UINT c, const INT* lpDx)
        extTextOutW = LINKER.downcallHandle(
                GDI32_LIB.find("ExtTextOutW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.JAVA_INT,   // x
                        ValueLayout.JAVA_INT,   // y
                        ValueLayout.JAVA_INT,   // options
                        ValueLayout.ADDRESS,    // lprect (can be NULL)
                        ValueLayout.ADDRESS,    // lpString (wchar_t*)
                        ValueLayout.JAVA_INT,   // c (char count)
                        ValueLayout.ADDRESS     // lpDx (can be NULL)
                )
        );

        // BOOL GetTextExtentPoint32W(HDC hdc, LPCWSTR lpString, int c, LPSIZE psizl)
        getTextExtentPoint32W = LINKER.downcallHandle(
                GDI32_LIB.find("GetTextExtentPoint32W").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.ADDRESS,    // lpString (wchar_t*)
                        ValueLayout.JAVA_INT,   // c (char count)
                        ValueLayout.ADDRESS     // psizl (SIZE* - out param)
                )
        );

        // DWORD GetGlyphIndicesW(HDC hdc, LPCWSTR lpstr, int c, LPWORD pgi, DWORD fl)
        getGlyphIndicesW = LINKER.downcallHandle(
                GDI32_LIB.find("GetGlyphIndicesW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // returns glyph count or GDI_ERROR
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.ADDRESS,    // lpstr (wchar_t*)
                        ValueLayout.JAVA_INT,   // c (char count)
                        ValueLayout.ADDRESS,    // pgi (WORD* out)
                        ValueLayout.JAVA_INT    // fl (flags)
                )
        );

        // int GetDeviceCaps(HDC hdc, int index)
        getDeviceCaps = LINKER.downcallHandle(
                GDI32_LIB.find("GetDeviceCaps").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // int return
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.JAVA_INT    // index
                )
        );

        // BOOL MoveToEx(HDC hdc, int x, int y, LPPOINT lppt)
        moveToEx = LINKER.downcallHandle(
                GDI32_LIB.find("MoveToEx").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.JAVA_INT,   // x
                        ValueLayout.JAVA_INT,   // y
                        ValueLayout.ADDRESS     // lppt (can be NULL)
                )
        );

        // BOOL LineTo(HDC hdc, int x, int y)
        lineTo = LINKER.downcallHandle(
                GDI32_LIB.find("LineTo").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.JAVA_INT,   // x
                        ValueLayout.JAVA_INT    // y
                )
        );

        // HGDIOBJ GetStockObject(int i)
        getStockObject = LINKER.downcallHandle(
                GDI32_LIB.find("GetStockObject").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HGDIOBJ return
                        ValueLayout.JAVA_INT    // stock object index
                )
        );

        // COLORREF SetDCPenColor(HDC hdc, COLORREF color)
        setDCPenColor = LINKER.downcallHandle(
                GDI32_LIB.find("SetDCPenColor").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // COLORREF return (previous color)
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.JAVA_INT    // color (COLORREF = 0x00BBGGRR)
                )
        );

        // COLORREF SetDCBrushColor(HDC hdc, COLORREF color)
        setDCBrushColor = LINKER.downcallHandle(
                GDI32_LIB.find("SetDCBrushColor").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // COLORREF return (previous color)
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.JAVA_INT    // color (COLORREF = 0x00BBGGRR)
                )
        );

        // COLORREF SetTextColor(HDC hdc, COLORREF color)
        setTextColor = LINKER.downcallHandle(
                GDI32_LIB.find("SetTextColor").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // COLORREF return (previous color)
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.JAVA_INT    // color (COLORREF = 0x00BBGGRR)
                )
        );

        // BOOL Rectangle(HDC hdc, int left, int top, int right, int bottom)
        rectangle = LINKER.downcallHandle(
                GDI32_LIB.find("Rectangle").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.JAVA_INT,   // left
                        ValueLayout.JAVA_INT,   // top
                        ValueLayout.JAVA_INT,   // right
                        ValueLayout.JAVA_INT    // bottom
                )
        );

        // DWORD GetCharacterPlacementW(HDC hdc, LPCWSTR lpString, int nCount,
        //                              int nMexExtent, LPGCP_RESULTSW lpResults, DWORD dwFlags)
        getCharacterPlacementW = LINKER.downcallHandle(
                GDI32_LIB.find("GetCharacterPlacementW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // DWORD return (width in low word, height in high word)
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.ADDRESS,    // lpString (wchar_t*)
                        ValueLayout.JAVA_INT,   // nCount
                        ValueLayout.JAVA_INT,   // nMexExtent
                        ValueLayout.ADDRESS,    // lpResults (GCP_RESULTSW*)
                        ValueLayout.JAVA_INT    // dwFlags
                )
        );

        // BOOL GetTextMetricsW(HDC hdc, LPTEXTMETRICW lptm)
        getTextMetricsW = LINKER.downcallHandle(
                GDI32_LIB.find("GetTextMetricsW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // BOOL return
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.ADDRESS     // lptm (TEXTMETRICW*)
                )
        );

        // int SetBkMode(HDC hdc, int mode)
        setBkMode = LINKER.downcallHandle(
                GDI32_LIB.find("SetBkMode").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // int return (previous mode)
                        ValueLayout.ADDRESS,    // hdc
                        ValueLayout.JAVA_INT    // mode
                )
        );

        // HPEN CreatePen(int iStyle, int cWidth, COLORREF color)
        createPen = LINKER.downcallHandle(
                GDI32_LIB.find("CreatePen").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.ADDRESS,    // HPEN return
                        ValueLayout.JAVA_INT,   // iStyle (e.g. PS_SOLID)
                        ValueLayout.JAVA_INT,   // cWidth (pen width in pixels)
                        ValueLayout.JAVA_INT    // color (COLORREF)
                )
        );

        // int GetObjectW(HANDLE h, int c, LPVOID pv)
        getObjectW = LINKER.downcallHandle(
                GDI32_LIB.find("GetObjectW").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,   // int return (bytes written)
                        ValueLayout.ADDRESS,    // h (GDI object handle)
                        ValueLayout.JAVA_INT,   // c (buffer size)
                        ValueLayout.ADDRESS     // pv (output buffer)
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
     * Create a logical font with the specified characteristics.
     *
     * @param height     Font height in pixels. Positive = cell height, Negative = character body height (em).
     * @param faceName   Font family name (e.g., "Consolas", "Segoe UI")
     * @param weight     Font weight (FW_NORMAL, FW_BOLD, etc.)
     * @param italic     True for italic
     * @param arena      Arena for allocating font name string
     * @return HFONT handle, or NULL on failure
     */
    public static MemorySegment CreateFontW(int height, String faceName, int weight, boolean italic, Arena arena) {
        return CreateFontW(height, faceName, weight, italic, false, false, arena);
    }

    public static MemorySegment CreateFontW(int height, String faceName, int weight, boolean italic, boolean underline, Arena arena) {
        return CreateFontW(height, faceName, weight, italic, underline, false, arena);
    }

    /**
     * Create a logical font with the specified characteristics.
     *
     * @param height     Font height in pixels. Positive = cell height, Negative = character body height (em).
     * @param faceName   Font family name (e.g., "Consolas", "Segoe UI")
     * @param weight     Font weight (FW_NORMAL, FW_BOLD, etc.)
     * @param italic     True for italic
     * @param underline  True for underline
     * @param strikeOut  True for strikethrough
     * @param arena      Arena for allocating font name string
     * @return HFONT handle, or NULL on failure
     */
    public static MemorySegment CreateFontW(int height, String faceName, int weight, boolean italic, boolean underline, boolean strikeOut, Arena arena) {
        try {
            // Convert font name to wide string (UTF-16LE)
            MemorySegment fontName = arena.allocate((faceName.length() + 1) * 2L);
            for (int i = 0; i < faceName.length(); i++) {
                fontName.set(ValueLayout.JAVA_CHAR, i * 2L, faceName.charAt(i));
            }

            return (MemorySegment) createFontW.invokeExact(
                    height,                 // cHeight
                    0,                      // cWidth (0 = auto)
                    0,                      // cEscapement
                    0,                      // cOrientation
                    weight,                 // cWeight
                    italic ? 1 : 0,         // bItalic
                    underline ? 1 : 0,      // bUnderline
                    strikeOut ? 1 : 0,      // bStrikeOut
                    DEFAULT_CHARSET,        // iCharSet
                    OUT_TT_PRECIS,          // iOutPrecision (prefer TrueType)
                    CLIP_DEFAULT_PRECIS,    // iClipPrecision
                    CLEARTYPE_QUALITY,      // iQuality
                    DEFAULT_PITCH | FF_DONTCARE,  // iPitchAndFamily
                    fontName                // pszFaceName
            );
        } catch (Throwable t) {
            throw new RuntimeException("CreateFontW failed", t);
        }
    }

    /**
     * Set the background mix mode for text operations.
     *
     * @param hdc  Device context handle
     * @param mode TRANSPARENT or OPAQUE
     * @return Previous mode
     */
    public static int SetBkMode(MemorySegment hdc, int mode) {
        try {
            return (int) setBkMode.invokeExact(hdc, mode);
        } catch (Throwable t) {
            throw new RuntimeException("SetBkMode failed", t);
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

    // LOGFONTW struct size and field offsets
    public static final int LOGFONTW_SIZE = 92;
    public static final int LF_HEIGHT = 0;
    public static final int LF_WIDTH = 4;
    public static final int LF_WEIGHT = 16;
    public static final int LF_ITALIC = 20;
    public static final int LF_FACENAME = 28;
    public static final int LF_FACESIZE = 32; // max wchars including null

    /**
     * Query the LOGFONTW struct from an existing font handle.
     *
     * @param hFont   Font handle (HFONT as long)
     * @param logFont Pre-allocated LOGFONTW buffer (at least 92 bytes)
     * @return bytes written, or 0 on failure
     */
    public static int GetLogFont(long hFont, MemorySegment logFont) {
        try {
            return (int) getObjectW.invokeExact(
                    MemorySegment.ofAddress(hFont),
                    LOGFONTW_SIZE,
                    logFont);
        } catch (Throwable t) {
            throw new RuntimeException("GetObjectW (LOGFONTW) failed", t);
        }
    }

    /**
     * Read the face name from a LOGFONTW struct.
     */
    public static String ReadLogFontFaceName(MemorySegment logFont) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < LF_FACESIZE; i++) {
            char c = logFont.get(ValueLayout.JAVA_CHAR, LF_FACENAME + i * 2L);
            if (c == 0) break;
            sb.append(c);
        }
        return sb.toString();
    }

    /**
     * Write a face name into a LOGFONTW struct at the lfFaceName offset.
     */
    public static void WriteLogFontFaceName(MemorySegment logFont, String name) {
        int len = Math.min(name.length(), LF_FACESIZE - 1);
        for (int i = 0; i < len; i++) {
            logFont.set(ValueLayout.JAVA_CHAR, LF_FACENAME + i * 2L, name.charAt(i));
        }
        logFont.set(ValueLayout.JAVA_CHAR, LF_FACENAME + len * 2L, (char) 0);
    }

    /**
     * Create a logical pen with specified style, width, and color.
     * The caller must delete the pen with {@link #DeleteObject} when done.
     *
     * @param style Pen style (e.g. {@link #PS_SOLID})
     * @param width Pen width in pixels
     * @param color Color as COLORREF (0x00BBGGRR)
     * @return Handle to the created pen
     */
    public static MemorySegment CreatePen(int style, int width, int color) {
        try {
            return (MemorySegment) createPen.invokeExact(style, width, color);
        } catch (Throwable t) {
            throw new RuntimeException("CreatePen failed", t);
        }
    }

    /**
     * Draw text at exact pixel position using ExtTextOutW.
     * Designed for single-character drawing with a pre-allocated buffer.
     *
     * @param hdc        Device context handle (as MemorySegment)
     * @param x          X coordinate
     * @param y          Y coordinate
     * @param charBuffer Buffer containing wchar_t character(s)
     * @param charCount  Number of characters to draw
     * @return true if successful
     */
    public static boolean ExtTextOutW(MemorySegment hdc, int x, int y,
                                       MemorySegment charBuffer, int charCount) {
        try {
            int result = (int) extTextOutW.invokeExact(
                    hdc,
                    x,
                    y,
                    0,                    // options
                    MemorySegment.NULL,   // lprect
                    charBuffer,
                    charCount,
                    MemorySegment.NULL    // lpDx (not needed for single char)
            );
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("ExtTextOutW failed", t);
        }
    }

    /** Flag for GetGlyphIndicesW: report missing glyphs as 0xFFFF (notdef). */
    public static final int GGI_MARK_NONEXISTING_GLYPHS = 0x0001;

    /**
     * Whether the font currently selected into {@code hdc} contains a glyph for
     * the given UTF-16 code unit. Uses GetGlyphIndicesW: a missing glyph comes
     * back as index 0xFFFF.
     *
     * @param hdc       device context with the target font selected
     * @param ch        the character to test
     * @param charBuf   a reusable 1-wchar buffer
     * @param glyphOut  a reusable 1-WORD (short) output buffer
     * @return true if the font has a real glyph for {@code ch}
     */
    public static boolean HasGlyph(MemorySegment hdc, char ch,
                                   MemorySegment charBuf, MemorySegment glyphOut) {
        charBuf.set(ValueLayout.JAVA_CHAR, 0, ch);
        try {
            int result = (int) getGlyphIndicesW.invokeExact(
                    hdc, charBuf, 1, glyphOut, GGI_MARK_NONEXISTING_GLYPHS);
            if (result == -1) {  // GDI_ERROR
                return true;     // can't tell — assume present, draw with primary
            }
            int glyph = glyphOut.get(ValueLayout.JAVA_SHORT, 0) & 0xFFFF;
            return glyph != 0xFFFF;
        } catch (Throwable t) {
            throw new RuntimeException("GetGlyphIndicesW failed", t);
        }
    }

    /**
     * Measure text extent using GetTextExtentPoint32W.
     *
     * @param hdc        Device context handle (with font selected)
     * @param charBuffer Buffer containing wchar_t character(s)
     * @param charCount  Number of characters
     * @param arena      Arena for allocating SIZE struct
     * @return TextExtent with width (cx) and height (cy), or null on failure
     */
    public static TextExtent GetTextExtentPoint32W(MemorySegment hdc, MemorySegment charBuffer,
                                                    int charCount, Arena arena) {
        MemorySegment size = arena.allocate(SIZE);
        try {
            int result = (int) getTextExtentPoint32W.invokeExact(hdc, charBuffer, charCount, size);
            if (result == 0) {
                return null;
            }
            int cx = size.get(ValueLayout.JAVA_INT, 0);
            int cy = size.get(ValueLayout.JAVA_INT, 4);
            return new TextExtent(cx, cy);
        } catch (Throwable t) {
            throw new RuntimeException("GetTextExtentPoint32W failed", t);
        }
    }

    /**
     * Get device capabilities such as DPI.
     *
     * @param hdc   Device context handle
     * @param index Capability index (e.g., LOGPIXELSX, LOGPIXELSY)
     * @return The requested capability value
     */
    public static int GetDeviceCaps(MemorySegment hdc, int index) {
        try {
            return (int) getDeviceCaps.invokeExact(hdc, index);
        } catch (Throwable t) {
            throw new RuntimeException("GetDeviceCaps failed", t);
        }
    }

    /**
     * Move the current position to specified coordinates.
     *
     * @param hdc Device context handle
     * @param x   X coordinate
     * @param y   Y coordinate
     * @return true if successful
     */
    public static boolean MoveToEx(MemorySegment hdc, int x, int y) {
        try {
            int result = (int) moveToEx.invokeExact(hdc, x, y, MemorySegment.NULL);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("MoveToEx failed", t);
        }
    }

    /**
     * Draw a line from current position to specified coordinates.
     *
     * @param hdc Device context handle
     * @param x   X coordinate
     * @param y   Y coordinate
     * @return true if successful
     */
    public static boolean LineTo(MemorySegment hdc, int x, int y) {
        try {
            int result = (int) lineTo.invokeExact(hdc, x, y);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("LineTo failed", t);
        }
    }

    /**
     * Get a stock GDI object.
     *
     * @param stockObject Stock object index (e.g., DC_PEN)
     * @return Handle to the stock object
     */
    public static MemorySegment GetStockObject(int stockObject) {
        try {
            return (MemorySegment) getStockObject.invokeExact(stockObject);
        } catch (Throwable t) {
            throw new RuntimeException("GetStockObject failed", t);
        }
    }

    /**
     * Set the DC pen color. Must select DC_PEN into the DC first.
     *
     * @param hdc   Device context handle
     * @param color Color as COLORREF (0x00BBGGRR)
     * @return Previous pen color, or CLR_INVALID on failure
     */
    public static int SetDCPenColor(MemorySegment hdc, int color) {
        try {
            return (int) setDCPenColor.invokeExact(hdc, color);
        } catch (Throwable t) {
            throw new RuntimeException("SetDCPenColor failed", t);
        }
    }

    /**
     * Set the DC brush color. Must select DC_BRUSH into the DC first.
     *
     * @param hdc   Device context handle
     * @param color Color as COLORREF (0x00BBGGRR)
     * @return Previous brush color, or CLR_INVALID on failure
     */
    public static int SetDCBrushColor(MemorySegment hdc, int color) {
        try {
            return (int) setDCBrushColor.invokeExact(hdc, color);
        } catch (Throwable t) {
            throw new RuntimeException("SetDCBrushColor failed", t);
        }
    }

    /**
     * Set the text color for subsequent text drawing operations.
     *
     * @param hdc   Device context handle
     * @param color Color as COLORREF (0x00BBGGRR)
     * @return Previous text color, or CLR_INVALID on failure
     */
    public static int SetTextColor(MemorySegment hdc, int color) {
        try {
            return (int) setTextColor.invokeExact(hdc, color);
        } catch (Throwable t) {
            throw new RuntimeException("SetTextColor failed", t);
        }
    }

    /**
     * Draw a filled rectangle using the current brush and pen.
     * The rectangle is filled with the current brush and outlined with the current pen.
     * Note: The right and bottom edges are excluded (GDI convention).
     *
     * @param hdc    Device context handle
     * @param left   Left edge
     * @param top    Top edge
     * @param right  Right edge (excluded)
     * @param bottom Bottom edge (excluded)
     * @return true if successful
     */
    public static boolean Rectangle(MemorySegment hdc, int left, int top, int right, int bottom) {
        try {
            int result = (int) rectangle.invokeExact(hdc, left, top, right, bottom);
            return result != 0;
        } catch (Throwable t) {
            throw new RuntimeException("Rectangle failed", t);
        }
    }

    /**
     * Convert RGB values to COLORREF format (0x00BBGGRR).
     */
    public static int RGB(int r, int g, int b) {
        return (b << 16) | (g << 8) | r;
    }

    /**
     * Get character advance widths with kerning applied using GetCharacterPlacementW.
     * Returns the advance width of each character (distance to next character origin).
     *
     * @param hdc   Device context handle (with font selected)
     * @param text  The text to measure
     * @param arena Arena for allocating temporary buffers
     * @return Array of advance widths for each character, or null on failure
     */
    public static int[] GetCharacterPlacementW(MemorySegment hdc, String text, Arena arena) {
        if (text == null || text.isEmpty()) {
            return new int[0];
        }

        int len = text.length();

        // Allocate string buffer
        MemorySegment strBuf = arena.allocate(ValueLayout.JAVA_CHAR, len);
        for (int i = 0; i < len; i++) {
            strBuf.setAtIndex(ValueLayout.JAVA_CHAR, i, text.charAt(i));
        }

        // Allocate lpDx array (advance width per character)
        MemorySegment dxArray = arena.allocate(ValueLayout.JAVA_INT, len);

        // Allocate and initialize GCP_RESULTSW structure
        MemorySegment results = arena.allocate(GCP_RESULTSW);
        results.set(ValueLayout.JAVA_INT, OFF_GCP_lStructSize, (int) GCP_RESULTSW.byteSize());
        results.set(ValueLayout.ADDRESS, OFF_GCP_lpDx, dxArray);
        results.set(ValueLayout.JAVA_INT, OFF_GCP_nGlyphs, len);  // must set buffer size

        try {
            int ret = (int) getCharacterPlacementW.invokeExact(
                    hdc,
                    strBuf,
                    len,
                    0,              // nMexExtent (not used without GCP_MAXEXTENT)
                    results,
                    GCP_USEKERNING
            );

            if (ret == 0) {
                return null;
            }

            // Extract advance widths from the array
            int[] widths = new int[len];
            for (int i = 0; i < len; i++) {
                widths[i] = dxArray.getAtIndex(ValueLayout.JAVA_INT, i);
            }
            return widths;

        } catch (Throwable t) {
            throw new RuntimeException("GetCharacterPlacementW failed", t);
        }
    }

    /**
     * Get first character's advance width for a 2-char string using pre-allocated buffers.
     * Optimized for repeated calls - no allocations.
     *
     * @param hdc        Device context handle (with font selected)
     * @param charBuffer Pre-allocated buffer for 2 wchar_t (4 bytes), caller sets the chars
     * @param dxArray    Pre-allocated buffer for 2 ints (8 bytes)
     * @param gcpResults Pre-allocated GCP_RESULTSW struct
     * @return Advance width of first character, or 0 on failure
     */
    public static int GetCharPairWidth(MemorySegment hdc,
                                        MemorySegment charBuffer,
                                        MemorySegment dxArray,
                                        MemorySegment gcpResults) {
        // Initialize GCP_RESULTSW
        gcpResults.set(ValueLayout.JAVA_INT, OFF_GCP_lStructSize, (int) GCP_RESULTSW.byteSize());
        gcpResults.set(ValueLayout.ADDRESS, OFF_GCP_lpDx, dxArray);
        gcpResults.set(ValueLayout.JAVA_INT, OFF_GCP_nGlyphs, 2);

        try {
            int ret = (int) getCharacterPlacementW.invokeExact(
                    hdc,
                    charBuffer,
                    2,
                    0,
                    gcpResults,
                    GCP_USEKERNING
            );

            if (ret == 0) {
                return 0;
            }

            return dxArray.getAtIndex(ValueLayout.JAVA_INT, 0);

        } catch (Throwable t) {
            throw new RuntimeException("GetCharPairWidth failed", t);
        }
    }

    /**
     * Get font metrics for the currently selected font using GetTextMetricsW.
     * Returns ascent, descent, and other font metrics needed for text layout.
     *
     * @param hdc   Device context handle (with font selected)
     * @param arena Arena for allocating TEXTMETRICW struct
     * @return TextMetrics containing font measurements, or null on failure
     */
    public static TextMetrics GetTextMetricsW(MemorySegment hdc, Arena arena) {
        MemorySegment tm = arena.allocate(TEXTMETRICW);
        try {
            int result = (int) getTextMetricsW.invokeExact(hdc, tm);
            if (result == 0) {
                return null;
            }
            return new TextMetrics(
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmHeight),
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmAscent),
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmDescent),
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmInternalLeading),
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmExternalLeading),
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmAveCharWidth),
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmMaxCharWidth),
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmWeight),
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmOverhang),
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmDigitizedAspectX),
                    tm.get(ValueLayout.JAVA_INT, OFF_TM_tmDigitizedAspectY),
                    tm.get(ValueLayout.JAVA_CHAR, OFF_TM_tmFirstChar),
                    tm.get(ValueLayout.JAVA_CHAR, OFF_TM_tmLastChar),
                    tm.get(ValueLayout.JAVA_CHAR, OFF_TM_tmDefaultChar),
                    tm.get(ValueLayout.JAVA_CHAR, OFF_TM_tmBreakChar),
                    tm.get(ValueLayout.JAVA_BYTE, OFF_TM_tmItalic) != 0,
                    tm.get(ValueLayout.JAVA_BYTE, OFF_TM_tmUnderlined) != 0,
                    tm.get(ValueLayout.JAVA_BYTE, OFF_TM_tmStruckOut) != 0,
                    Byte.toUnsignedInt(tm.get(ValueLayout.JAVA_BYTE, OFF_TM_tmPitchAndFamily)),
                    Byte.toUnsignedInt(tm.get(ValueLayout.JAVA_BYTE, OFF_TM_tmCharSet))
            );
        } catch (Throwable t) {
            throw new RuntimeException("GetTextMetricsW failed", t);
        }
    }

    /**
     * Result from CreateDIBSection containing bitmap handle and pixel data pointer.
     */
    public record DIBSectionResult(MemorySegment bitmap, MemorySegment pixels) {}

    /**
     * Result from GetTextExtentPoint32W containing width and height.
     */
    public record TextExtent(int cx, int cy) {}

    /**
     * Font metrics from GetTextMetricsW.
     * Contains all fields from the Windows TEXTMETRICW structure.
     */
    public record TextMetrics(
            int height,           // tmHeight: total height of font
            int ascent,           // tmAscent: units above baseline
            int descent,          // tmDescent: units below baseline
            int internalLeading,  // tmInternalLeading: space inside height for accents
            int externalLeading,  // tmExternalLeading: recommended line spacing
            int aveCharWidth,     // tmAveCharWidth: average character width
            int maxCharWidth,     // tmMaxCharWidth: widest character width
            int weight,           // tmWeight: font weight (400=normal, 700=bold)
            int overhang,         // tmOverhang: extra width for synthesized styles
            int digitizedAspectX, // tmDigitizedAspectX: horizontal aspect of design device
            int digitizedAspectY, // tmDigitizedAspectY: vertical aspect of design device
            char firstChar,       // tmFirstChar: first character defined in font
            char lastChar,        // tmLastChar: last character defined in font
            char defaultChar,     // tmDefaultChar: character substituted for undefined chars
            char breakChar,       // tmBreakChar: character used for word breaks
            boolean italic,       // tmItalic: true if italic
            boolean underlined,   // tmUnderlined: true if underlined
            boolean struckOut,    // tmStruckOut: true if strikeout
            int pitchAndFamily,   // tmPitchAndFamily: pitch and font family flags
            int charSet           // tmCharSet: character set identifier
    ) {
        private static final int TMPF_FIXED_PITCH = 0x01;
        private static final int FW_BOLD = 700;

        /** Returns true if this is a monospace font. */
        public boolean isMonospace() {
            return (pitchAndFamily & TMPF_FIXED_PITCH) == 0;
        }

        /** Returns true if this is a bold font (weight >= 700). */
        public boolean isBold() {
            return weight >= FW_BOLD;
        }
    }
}
