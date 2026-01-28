package com.sodol.infra.windows;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;

/**
 * FFM bindings to Windows DirectWrite (dwrite.dll) for text layout and rendering.
 * Requires Java 22+ (FFM API is stable).
 *
 * <p>DirectWrite uses COM interfaces with vtables. Each interface pointer points to a vtable,
 * and methods are called by index into that vtable.</p>
 *
 * <p>Vtable indices from official Windows SDK 10.0.26100.0 dwrite.h</p>
 */
public final class DWrite {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena GLOBAL_ARENA = Arena.global();
    private static final SymbolLookup DWRITE_LIB;

    // DWRITE_FACTORY_TYPE
    public static final int DWRITE_FACTORY_TYPE_SHARED = 0;
    public static final int DWRITE_FACTORY_TYPE_ISOLATED = 1;

    // DWRITE_FONT_WEIGHT
    public static final int DWRITE_FONT_WEIGHT_THIN = 100;
    public static final int DWRITE_FONT_WEIGHT_EXTRA_LIGHT = 200;
    public static final int DWRITE_FONT_WEIGHT_LIGHT = 300;
    public static final int DWRITE_FONT_WEIGHT_SEMI_LIGHT = 350;
    public static final int DWRITE_FONT_WEIGHT_NORMAL = 400;
    public static final int DWRITE_FONT_WEIGHT_MEDIUM = 500;
    public static final int DWRITE_FONT_WEIGHT_SEMI_BOLD = 600;
    public static final int DWRITE_FONT_WEIGHT_BOLD = 700;
    public static final int DWRITE_FONT_WEIGHT_EXTRA_BOLD = 800;
    public static final int DWRITE_FONT_WEIGHT_BLACK = 900;

    // DWRITE_FONT_STYLE
    public static final int DWRITE_FONT_STYLE_NORMAL = 0;
    public static final int DWRITE_FONT_STYLE_OBLIQUE = 1;
    public static final int DWRITE_FONT_STYLE_ITALIC = 2;

    // DWRITE_FONT_STRETCH
    public static final int DWRITE_FONT_STRETCH_NORMAL = 5;

    // DWRITE_TEXT_ALIGNMENT
    public static final int DWRITE_TEXT_ALIGNMENT_LEADING = 0;
    public static final int DWRITE_TEXT_ALIGNMENT_TRAILING = 1;
    public static final int DWRITE_TEXT_ALIGNMENT_CENTER = 2;
    public static final int DWRITE_TEXT_ALIGNMENT_JUSTIFIED = 3;

    // DWRITE_PARAGRAPH_ALIGNMENT
    public static final int DWRITE_PARAGRAPH_ALIGNMENT_NEAR = 0;
    public static final int DWRITE_PARAGRAPH_ALIGNMENT_FAR = 1;
    public static final int DWRITE_PARAGRAPH_ALIGNMENT_CENTER = 2;

    // DWRITE_WORD_WRAPPING
    public static final int DWRITE_WORD_WRAPPING_WRAP = 0;
    public static final int DWRITE_WORD_WRAPPING_NO_WRAP = 1;

    // IID for IDWriteFactory
    // {b859ee5a-d838-4b5b-a2e8-1adc7d93db48}
    private static final byte[] IID_IDWriteFactory = new byte[] {
        0x5a, (byte)0xee, 0x59, (byte)0xb8,  // Data1 (little-endian)
        0x38, (byte)0xd8,                     // Data2
        0x5b, 0x4b,                           // Data3
        (byte)0xa2, (byte)0xe8, 0x1a, (byte)0xdc, 0x7d, (byte)0x93, (byte)0xdb, 0x48  // Data4
    };

    // DWRITE_TEXT_METRICS layout (36 bytes)
    public static final StructLayout DWRITE_TEXT_METRICS = MemoryLayout.structLayout(
            ValueLayout.JAVA_FLOAT.withName("left"),
            ValueLayout.JAVA_FLOAT.withName("top"),
            ValueLayout.JAVA_FLOAT.withName("width"),
            ValueLayout.JAVA_FLOAT.withName("widthIncludingTrailingWhitespace"),
            ValueLayout.JAVA_FLOAT.withName("height"),
            ValueLayout.JAVA_FLOAT.withName("layoutWidth"),
            ValueLayout.JAVA_FLOAT.withName("layoutHeight"),
            ValueLayout.JAVA_INT.withName("maxBidiReorderingDepth"),
            ValueLayout.JAVA_INT.withName("lineCount")
    );

    // DWRITE_CLUSTER_METRICS layout (8 bytes)
    public static final StructLayout DWRITE_CLUSTER_METRICS = MemoryLayout.structLayout(
            ValueLayout.JAVA_FLOAT.withName("width"),
            ValueLayout.JAVA_SHORT.withName("length"),
            ValueLayout.JAVA_SHORT.withName("flags")  // bit flags: canWrapLineAfter, isWhitespace, etc.
    );

    // DWRITE_LINE_METRICS layout (24 bytes)
    public static final StructLayout DWRITE_LINE_METRICS = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("length"),
            ValueLayout.JAVA_INT.withName("trailingWhitespaceLength"),
            ValueLayout.JAVA_INT.withName("newlineLength"),
            ValueLayout.JAVA_FLOAT.withName("height"),
            ValueLayout.JAVA_FLOAT.withName("baseline"),
            ValueLayout.JAVA_INT.withName("isTrimmed")  // BOOL
    );

    // DWriteCreateFactory
    private static final MethodHandle dwriteCreateFactory;

    static {
        DWRITE_LIB = SymbolLookup.libraryLookup("dwrite", GLOBAL_ARENA);

        // HRESULT DWriteCreateFactory(
        //     DWRITE_FACTORY_TYPE factoryType,
        //     REFIID iid,
        //     IUnknown **factory
        // )
        dwriteCreateFactory = LINKER.downcallHandle(
                DWRITE_LIB.find("DWriteCreateFactory").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,    // HRESULT
                        ValueLayout.JAVA_INT,    // factoryType
                        ValueLayout.ADDRESS,     // iid
                        ValueLayout.ADDRESS      // factory
                )
        );
    }

    private DWrite() {}

    // ========================================================================
    // COM interface method calling helpers
    // ========================================================================

    private static MemorySegment getVtableMethod(MemorySegment pInterface, int methodIndex) {
        MemorySegment vtable = pInterface.get(ValueLayout.ADDRESS, 0).reinterpret(1024);
        return vtable.get(ValueLayout.ADDRESS, methodIndex * 8L);
    }

    // ========================================================================
    // Factory creation
    // ========================================================================

    /**
     * Creates a DirectWrite factory.
     *
     * @param arena arena for allocations
     * @return pointer to IDWriteFactory, or NULL on failure
     */
    public static MemorySegment createFactory(Arena arena) {
        try {
            MemorySegment iid = arena.allocate(16);
            iid.copyFrom(MemorySegment.ofArray(IID_IDWriteFactory));

            MemorySegment ppFactory = arena.allocate(ValueLayout.ADDRESS);

            int hr = (int) dwriteCreateFactory.invokeExact(
                    DWRITE_FACTORY_TYPE_SHARED,
                    iid,
                    ppFactory
            );

            if (hr < 0) {
                System.err.println("DWriteCreateFactory failed: 0x" + Integer.toHexString(hr));
                return MemorySegment.NULL;
            }

            return ppFactory.get(ValueLayout.ADDRESS, 0);
        } catch (Throwable e) {
            throw new RuntimeException("DWriteCreateFactory failed", e);
        }
    }

    // ========================================================================
    // IDWriteFactory methods (vtable indices from SDK)
    // IUnknown: 0=QueryInterface, 1=AddRef, 2=Release
    // IDWriteFactory: 3=GetSystemFontCollection, ..., 15=CreateTextFormat, ..., 18=CreateTextLayout
    // ========================================================================

    private static final int VTABLE_Factory_CreateTextFormat = 15;
    private static final int VTABLE_Factory_CreateTextLayout = 18;

    /**
     * Creates a text format object.
     *
     * @param pFactory IDWriteFactory pointer
     * @param fontFamilyName font family (e.g., "Consolas", "Segoe UI")
     * @param fontSize font size in DIPs
     * @param fontWeight font weight (use DWRITE_FONT_WEIGHT_* constants)
     * @param fontStyle font style (use DWRITE_FONT_STYLE_* constants)
     * @param arena arena for allocations
     * @return pointer to IDWriteTextFormat, or NULL on failure
     */
    public static MemorySegment createTextFormat(MemorySegment pFactory, String fontFamilyName,
                                                  float fontSize, int fontWeight, int fontStyle, Arena arena) {
        try {
            // Convert font family name to wide string (UTF-16LE)
            MemorySegment fontFamily = arena.allocateFrom(fontFamilyName, java.nio.charset.StandardCharsets.UTF_16LE);
            // Ensure null terminator
            MemorySegment fontFamilyWithNull = arena.allocate((fontFamilyName.length() + 1) * 2L);
            fontFamilyWithNull.copyFrom(fontFamily);

            // Locale name (empty string for default)
            MemorySegment localeName = arena.allocate(2);  // L""

            MemorySegment ppTextFormat = arena.allocate(ValueLayout.ADDRESS);

            MemorySegment methodPtr = getVtableMethod(pFactory.reinterpret(1024), VTABLE_Factory_CreateTextFormat);

            // HRESULT CreateTextFormat(
            //     [in] const WCHAR *fontFamilyName,
            //     IDWriteFontCollection *fontCollection,  // NULL for system
            //     DWRITE_FONT_WEIGHT fontWeight,
            //     DWRITE_FONT_STYLE fontStyle,
            //     DWRITE_FONT_STRETCH fontStretch,
            //     FLOAT fontSize,
            //     [in] const WCHAR *localeName,
            //     [out] IDWriteTextFormat **textFormat
            // )
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,    // HRESULT
                            ValueLayout.ADDRESS,     // this
                            ValueLayout.ADDRESS,     // fontFamilyName
                            ValueLayout.ADDRESS,     // fontCollection (NULL)
                            ValueLayout.JAVA_INT,    // fontWeight
                            ValueLayout.JAVA_INT,    // fontStyle
                            ValueLayout.JAVA_INT,    // fontStretch
                            ValueLayout.JAVA_FLOAT,  // fontSize
                            ValueLayout.ADDRESS,     // localeName
                            ValueLayout.ADDRESS      // ppTextFormat
                    )
            );

            int hr = (int) mh.invokeExact(pFactory, fontFamilyWithNull, MemorySegment.NULL,
                    fontWeight, fontStyle, DWRITE_FONT_STRETCH_NORMAL, fontSize,
                    localeName, ppTextFormat);

            if (hr < 0) {
                System.err.println("CreateTextFormat failed: 0x" + Integer.toHexString(hr));
                return MemorySegment.NULL;
            }

            return ppTextFormat.get(ValueLayout.ADDRESS, 0);
        } catch (Throwable e) {
            throw new RuntimeException("CreateTextFormat failed", e);
        }
    }

    /**
     * Creates a text layout object for measuring and rendering text.
     *
     * @param pFactory IDWriteFactory pointer
     * @param text the text to layout
     * @param pTextFormat IDWriteTextFormat pointer
     * @param maxWidth maximum width for layout
     * @param maxHeight maximum height for layout
     * @param arena arena for allocations
     * @return pointer to IDWriteTextLayout, or NULL on failure
     */
    public static MemorySegment createTextLayout(MemorySegment pFactory, String text,
                                                  MemorySegment pTextFormat, float maxWidth, float maxHeight, Arena arena) {
        try {
            // Convert text to wide string (UTF-16LE)
            MemorySegment textStr = arena.allocate((text.length() + 1) * 2L);
            for (int i = 0; i < text.length(); i++) {
                textStr.set(ValueLayout.JAVA_CHAR, i * 2L, text.charAt(i));
            }

            MemorySegment ppTextLayout = arena.allocate(ValueLayout.ADDRESS);

            MemorySegment methodPtr = getVtableMethod(pFactory.reinterpret(1024), VTABLE_Factory_CreateTextLayout);

            // HRESULT CreateTextLayout(
            //     [in] const WCHAR *string,
            //     UINT32 stringLength,
            //     IDWriteTextFormat *textFormat,
            //     FLOAT maxWidth,
            //     FLOAT maxHeight,
            //     [out] IDWriteTextLayout **textLayout
            // )
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,    // HRESULT
                            ValueLayout.ADDRESS,     // this
                            ValueLayout.ADDRESS,     // string
                            ValueLayout.JAVA_INT,    // stringLength
                            ValueLayout.ADDRESS,     // textFormat
                            ValueLayout.JAVA_FLOAT,  // maxWidth
                            ValueLayout.JAVA_FLOAT,  // maxHeight
                            ValueLayout.ADDRESS      // ppTextLayout
                    )
            );

            int hr = (int) mh.invokeExact(pFactory, textStr, text.length(), pTextFormat, maxWidth, maxHeight, ppTextLayout);

            if (hr < 0) {
                System.err.println("CreateTextLayout failed: 0x" + Integer.toHexString(hr));
                return MemorySegment.NULL;
            }

            return ppTextLayout.get(ValueLayout.ADDRESS, 0);
        } catch (Throwable e) {
            throw new RuntimeException("CreateTextLayout failed", e);
        }
    }

    /**
     * Creates a text layout from a pre-allocated wchar buffer.
     * Optimized version that avoids String allocation.
     */
    public static MemorySegment createTextLayout(MemorySegment pFactory, MemorySegment charBuffer, int charCount,
                                                  MemorySegment pTextFormat, float maxWidth, float maxHeight,
                                                  MemorySegment ppTextLayout) {
        try {
            MemorySegment methodPtr = getVtableMethod(pFactory.reinterpret(1024), VTABLE_Factory_CreateTextLayout);

            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,    // HRESULT
                            ValueLayout.ADDRESS,     // this
                            ValueLayout.ADDRESS,     // string
                            ValueLayout.JAVA_INT,    // stringLength
                            ValueLayout.ADDRESS,     // textFormat
                            ValueLayout.JAVA_FLOAT,  // maxWidth
                            ValueLayout.JAVA_FLOAT,  // maxHeight
                            ValueLayout.ADDRESS      // ppTextLayout
                    )
            );

            int hr = (int) mh.invokeExact(pFactory, charBuffer, charCount, pTextFormat, maxWidth, maxHeight, ppTextLayout);

            if (hr < 0) {
                return MemorySegment.NULL;
            }

            return ppTextLayout.get(ValueLayout.ADDRESS, 0);
        } catch (Throwable e) {
            throw new RuntimeException("CreateTextLayout failed", e);
        }
    }

    // ========================================================================
    // IDWriteTextFormat methods (vtable indices from SDK)
    // IUnknown: 0-2
    // IDWriteTextFormat: 3=SetTextAlignment, ..., 25=GetFontSize, ...
    // ========================================================================

    private static final int VTABLE_TextFormat_SetWordWrapping = 5;
    private static final int VTABLE_TextFormat_GetFontSize = 25;

    /**
     * Gets the font size from a text format.
     *
     * @param pTextFormat IDWriteTextFormat pointer
     * @return font size in DIPs
     */
    public static float getFontSize(MemorySegment pTextFormat) {
        try {
            MemorySegment methodPtr = getVtableMethod(pTextFormat.reinterpret(1024), VTABLE_TextFormat_GetFontSize);

            // FLOAT GetFontSize()
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(ValueLayout.JAVA_FLOAT, ValueLayout.ADDRESS)
            );

            return (float) mh.invokeExact(pTextFormat);
        } catch (Throwable e) {
            throw new RuntimeException("GetFontSize failed", e);
        }
    }

    /**
     * Sets word wrapping mode.
     *
     * @param pTextFormat IDWriteTextFormat pointer
     * @param wordWrapping DWRITE_WORD_WRAPPING_* constant
     * @return HRESULT
     */
    public static int setWordWrapping(MemorySegment pTextFormat, int wordWrapping) {
        try {
            MemorySegment methodPtr = getVtableMethod(pTextFormat.reinterpret(1024), VTABLE_TextFormat_SetWordWrapping);

            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT)
            );

            return (int) mh.invokeExact(pTextFormat, wordWrapping);
        } catch (Throwable e) {
            throw new RuntimeException("SetWordWrapping failed", e);
        }
    }

    // ========================================================================
    // IDWriteTextLayout methods (extends IDWriteTextFormat, vtable indices from SDK)
    // Inherits 0-27 from IDWriteTextFormat
    // IDWriteTextLayout: 28=SetMaxWidth, ..., 60=GetMetrics, 62=GetClusterMetrics
    // ========================================================================

    private static final int VTABLE_TextLayout_GetLineMetrics = 59;
    private static final int VTABLE_TextLayout_GetMetrics = 60;
    private static final int VTABLE_TextLayout_GetClusterMetrics = 62;

    /**
     * Gets overall metrics for the text layout.
     *
     * @param pTextLayout IDWriteTextLayout pointer
     * @param arena arena for allocations
     * @return DWRITE_TEXT_METRICS struct, or NULL on failure
     */
    public static MemorySegment getMetrics(MemorySegment pTextLayout, Arena arena) {
        try {
            MemorySegment metrics = arena.allocate(DWRITE_TEXT_METRICS);

            MemorySegment methodPtr = getVtableMethod(pTextLayout.reinterpret(1024), VTABLE_TextLayout_GetMetrics);

            // HRESULT GetMetrics([out] DWRITE_TEXT_METRICS *textMetrics)
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS)
            );

            int hr = (int) mh.invokeExact(pTextLayout, metrics);
            if (hr < 0) {
                System.err.println("GetMetrics failed: 0x" + Integer.toHexString(hr));
                return MemorySegment.NULL;
            }

            return metrics;
        } catch (Throwable e) {
            throw new RuntimeException("GetMetrics failed", e);
        }
    }

    /**
     * Gets line metrics for the text layout.
     * For single-line text, returns one DWRITE_LINE_METRICS struct with height and baseline.
     *
     * @param pTextLayout IDWriteTextLayout pointer
     * @param arena arena for allocations
     * @return DWRITE_LINE_METRICS struct for first line, or NULL on failure
     */
    public static MemorySegment getLineMetrics(MemorySegment pTextLayout, Arena arena) {
        try {
            MemorySegment lineMetrics = arena.allocate(DWRITE_LINE_METRICS);
            MemorySegment actualCount = arena.allocate(ValueLayout.JAVA_INT);

            MemorySegment methodPtr = getVtableMethod(pTextLayout.reinterpret(1024), VTABLE_TextLayout_GetLineMetrics);

            // HRESULT GetLineMetrics(
            //     [out] DWRITE_LINE_METRICS *lineMetrics,
            //     UINT32 maxLineCount,
            //     [out] UINT32 *actualLineCount
            // )
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,    // HRESULT
                            ValueLayout.ADDRESS,     // this
                            ValueLayout.ADDRESS,     // lineMetrics
                            ValueLayout.JAVA_INT,    // maxLineCount
                            ValueLayout.ADDRESS      // actualLineCount
                    )
            );

            int hr = (int) mh.invokeExact(pTextLayout, lineMetrics, 1, actualCount);
            if (hr < 0 && hr != 0x8007007A) {  // ERROR_INSUFFICIENT_BUFFER is ok
                System.err.println("GetLineMetrics failed: 0x" + Integer.toHexString(hr));
                return MemorySegment.NULL;
            }

            return lineMetrics;
        } catch (Throwable e) {
            throw new RuntimeException("GetLineMetrics failed", e);
        }
    }

    /**
     * Reads line height from DWRITE_LINE_METRICS.
     */
    public static float getLineHeight(MemorySegment lineMetrics) {
        return lineMetrics.get(ValueLayout.JAVA_FLOAT, 12);  // offset of 'height' field
    }

    /**
     * Reads baseline from DWRITE_LINE_METRICS.
     * The baseline is the distance from top of line to the baseline (ascent).
     */
    public static float getLineBaseline(MemorySegment lineMetrics) {
        return lineMetrics.get(ValueLayout.JAVA_FLOAT, 16);  // offset of 'baseline' field
    }

    /**
     * Gets cluster metrics for the text layout.
     *
     * @param pTextLayout IDWriteTextLayout pointer
     * @param maxClusterCount maximum number of clusters to retrieve
     * @param arena arena for allocations
     * @return array of DWRITE_CLUSTER_METRICS, or NULL on failure
     */
    public static MemorySegment getClusterMetrics(MemorySegment pTextLayout, int maxClusterCount, Arena arena) {
        try {
            MemorySegment clusters = arena.allocate(DWRITE_CLUSTER_METRICS, maxClusterCount);
            MemorySegment actualCount = arena.allocate(ValueLayout.JAVA_INT);

            MemorySegment methodPtr = getVtableMethod(pTextLayout.reinterpret(1024), VTABLE_TextLayout_GetClusterMetrics);

            // HRESULT GetClusterMetrics(
            //     [out] DWRITE_CLUSTER_METRICS *clusterMetrics,
            //     UINT32 maxClusterCount,
            //     [out] UINT32 *actualClusterCount
            // )
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,    // HRESULT
                            ValueLayout.ADDRESS,     // this
                            ValueLayout.ADDRESS,     // clusterMetrics
                            ValueLayout.JAVA_INT,    // maxClusterCount
                            ValueLayout.ADDRESS      // actualClusterCount
                    )
            );

            int hr = (int) mh.invokeExact(pTextLayout, clusters, maxClusterCount, actualCount);
            if (hr < 0 && hr != 0x8007007A) {  // ERROR_INSUFFICIENT_BUFFER is ok, we get actualCount
                System.err.println("GetClusterMetrics failed: 0x" + Integer.toHexString(hr));
                return MemorySegment.NULL;
            }

            return clusters;
        } catch (Throwable e) {
            throw new RuntimeException("GetClusterMetrics failed", e);
        }
    }

    /**
     * Gets the actual cluster count for a text layout.
     *
     * @param pTextLayout IDWriteTextLayout pointer
     * @param arena arena for allocations
     * @return cluster count, or -1 on failure
     */
    public static int getClusterCount(MemorySegment pTextLayout, Arena arena) {
        try {
            MemorySegment actualCount = arena.allocate(ValueLayout.JAVA_INT);

            MemorySegment methodPtr = getVtableMethod(pTextLayout.reinterpret(1024), VTABLE_TextLayout_GetClusterMetrics);

            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS,
                            ValueLayout.ADDRESS,
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS
                    )
            );

            // Call with NULL buffer to get count
            int hr = (int) mh.invokeExact(pTextLayout, MemorySegment.NULL, 0, actualCount);
            // ERROR_INSUFFICIENT_BUFFER (0x8007007A) is expected - we get actualCount anyway

            return actualCount.get(ValueLayout.JAVA_INT, 0);
        } catch (Throwable e) {
            throw new RuntimeException("getClusterCount failed", e);
        }
    }

    // ========================================================================
    // Helper methods for reading metrics structs
    // ========================================================================

    /**
     * Reads width from DWRITE_TEXT_METRICS.
     */
    public static float getMetricsWidth(MemorySegment metrics) {
        return metrics.get(ValueLayout.JAVA_FLOAT, 8);  // offset of 'width' field
    }

    /**
     * Reads height from DWRITE_TEXT_METRICS.
     */
    public static float getMetricsHeight(MemorySegment metrics) {
        return metrics.get(ValueLayout.JAVA_FLOAT, 16);  // offset of 'height' field
    }

    /**
     * Reads cluster width from DWRITE_CLUSTER_METRICS array.
     */
    public static float getClusterWidth(MemorySegment clusters, int index) {
        return clusters.get(ValueLayout.JAVA_FLOAT, index * DWRITE_CLUSTER_METRICS.byteSize());
    }

    /**
     * Reads cluster character length from DWRITE_CLUSTER_METRICS array.
     */
    public static int getClusterLength(MemorySegment clusters, int index) {
        return clusters.get(ValueLayout.JAVA_SHORT, index * DWRITE_CLUSTER_METRICS.byteSize() + 4) & 0xFFFF;
    }

    // ========================================================================
    // COM Release helper
    // ========================================================================

    /**
     * Releases a COM object (calls IUnknown::Release).
     */
    public static int release(MemorySegment pInterface) {
        if (pInterface == null || pInterface.equals(MemorySegment.NULL)) {
            return 0;
        }
        try {
            MemorySegment methodPtr = getVtableMethod(pInterface.reinterpret(1024), 2);
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS)
            );
            return (int) mh.invokeExact(pInterface);
        } catch (Throwable e) {
            throw new RuntimeException("Release failed", e);
        }
    }
}
