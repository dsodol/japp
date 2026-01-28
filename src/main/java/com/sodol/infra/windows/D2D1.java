package com.sodol.infra.windows;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;

/**
 * FFM bindings to Windows Direct2D (d2d1.dll) for hardware-accelerated 2D graphics.
 * Requires Java 22+ (FFM API is stable).
 *
 * <p>Direct2D uses COM interfaces with vtables. Each interface pointer points to a vtable,
 * and methods are called by index into that vtable.</p>
 *
 * <p>Minimal bindings for POC - just enough to render shapes and clear the background.</p>
 */
public final class D2D1 {

    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena GLOBAL_ARENA = Arena.global();
    private static final SymbolLookup D2D1_LIB;

    // D2D1_FACTORY_TYPE
    public static final int D2D1_FACTORY_TYPE_SINGLE_THREADED = 0;
    public static final int D2D1_FACTORY_TYPE_MULTI_THREADED = 1;

    // D2D1_RENDER_TARGET_TYPE
    public static final int D2D1_RENDER_TARGET_TYPE_DEFAULT = 0;
    public static final int D2D1_RENDER_TARGET_TYPE_SOFTWARE = 1;
    public static final int D2D1_RENDER_TARGET_TYPE_HARDWARE = 2;

    // D2D1_PRESENT_OPTIONS
    public static final int D2D1_PRESENT_OPTIONS_NONE = 0;
    public static final int D2D1_PRESENT_OPTIONS_RETAIN_CONTENTS = 1;
    public static final int D2D1_PRESENT_OPTIONS_IMMEDIATELY = 2;

    // D2D1_ALPHA_MODE
    public static final int D2D1_ALPHA_MODE_UNKNOWN = 0;
    public static final int D2D1_ALPHA_MODE_PREMULTIPLIED = 1;
    public static final int D2D1_ALPHA_MODE_STRAIGHT = 2;
    public static final int D2D1_ALPHA_MODE_IGNORE = 3;

    // DXGI_FORMAT (common values)
    public static final int DXGI_FORMAT_UNKNOWN = 0;
    public static final int DXGI_FORMAT_B8G8R8A8_UNORM = 87;

    // D2DERR error codes
    public static final int D2DERR_RECREATE_TARGET = 0x8899000C;

    // IID for ID2D1Factory
    // {06152247-6F50-465A-9245-118BFD3B6007}
    private static final byte[] IID_ID2D1Factory = new byte[] {
        0x47, 0x22, 0x15, 0x06,  // Data1 (little-endian)
        0x50, 0x6F,              // Data2
        0x5A, 0x46,              // Data3
        (byte)0x92, 0x45, 0x11, (byte)0x8B, (byte)0xFD, 0x3B, 0x60, 0x07  // Data4
    };

    // D2D1_COLOR_F layout: { FLOAT r, g, b, a; } = 16 bytes
    public static final StructLayout D2D1_COLOR_F = MemoryLayout.structLayout(
            ValueLayout.JAVA_FLOAT.withName("r"),
            ValueLayout.JAVA_FLOAT.withName("g"),
            ValueLayout.JAVA_FLOAT.withName("b"),
            ValueLayout.JAVA_FLOAT.withName("a")
    );

    // D2D1_POINT_2F layout: { FLOAT x, y; } = 8 bytes
    public static final StructLayout D2D1_POINT_2F = MemoryLayout.structLayout(
            ValueLayout.JAVA_FLOAT.withName("x"),
            ValueLayout.JAVA_FLOAT.withName("y")
    );

    // D2D1_RECT_F layout: { FLOAT left, top, right, bottom; } = 16 bytes
    public static final StructLayout D2D1_RECT_F = MemoryLayout.structLayout(
            ValueLayout.JAVA_FLOAT.withName("left"),
            ValueLayout.JAVA_FLOAT.withName("top"),
            ValueLayout.JAVA_FLOAT.withName("right"),
            ValueLayout.JAVA_FLOAT.withName("bottom")
    );

    // D2D1_SIZE_U layout: { UINT32 width, height; } = 8 bytes
    public static final StructLayout D2D1_SIZE_U = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("width"),
            ValueLayout.JAVA_INT.withName("height")
    );

    // D2D1_SIZE_F layout: { FLOAT width, height; } = 8 bytes
    public static final StructLayout D2D1_SIZE_F = MemoryLayout.structLayout(
            ValueLayout.JAVA_FLOAT.withName("width"),
            ValueLayout.JAVA_FLOAT.withName("height")
    );

    // D2D1_PIXEL_FORMAT: { DXGI_FORMAT format; D2D1_ALPHA_MODE alphaMode; } = 8 bytes
    public static final StructLayout D2D1_PIXEL_FORMAT = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("format"),
            ValueLayout.JAVA_INT.withName("alphaMode")
    );

    // D2D1_RENDER_TARGET_PROPERTIES (28 bytes)
    public static final StructLayout D2D1_RENDER_TARGET_PROPERTIES = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("type"),           // D2D1_RENDER_TARGET_TYPE
            D2D1_PIXEL_FORMAT.withName("pixelFormat"),       // 8 bytes
            ValueLayout.JAVA_FLOAT.withName("dpiX"),
            ValueLayout.JAVA_FLOAT.withName("dpiY"),
            ValueLayout.JAVA_INT.withName("usage"),          // D2D1_RENDER_TARGET_USAGE
            ValueLayout.JAVA_INT.withName("minLevel")        // D2D1_FEATURE_LEVEL
    );

    // D2D1_HWND_RENDER_TARGET_PROPERTIES (16 bytes)
    public static final StructLayout D2D1_HWND_RENDER_TARGET_PROPERTIES = MemoryLayout.structLayout(
            ValueLayout.ADDRESS.withName("hwnd"),            // HWND (8 bytes on 64-bit)
            D2D1_SIZE_U.withName("pixelSize"),               // 8 bytes
            ValueLayout.JAVA_INT.withName("presentOptions"), // D2D1_PRESENT_OPTIONS
            MemoryLayout.paddingLayout(4)                    // padding to 24 bytes? Let me recalculate
    );

    // D2D1CreateFactory
    private static final MethodHandle d2d1CreateFactory;

    static {
        D2D1_LIB = SymbolLookup.libraryLookup("d2d1", GLOBAL_ARENA);

        // HRESULT D2D1CreateFactory(
        //     D2D1_FACTORY_TYPE factoryType,
        //     REFIID riid,
        //     const D2D1_FACTORY_OPTIONS *pFactoryOptions,  // can be NULL
        //     void **ppIFactory
        // )
        d2d1CreateFactory = LINKER.downcallHandle(
                D2D1_LIB.find("D2D1CreateFactory").orElseThrow(),
                FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,    // HRESULT
                        ValueLayout.JAVA_INT,    // factoryType
                        ValueLayout.ADDRESS,     // riid
                        ValueLayout.ADDRESS,     // pFactoryOptions (NULL)
                        ValueLayout.ADDRESS      // ppIFactory
                )
        );
    }

    private D2D1() {}

    // ========================================================================
    // Factory creation
    // ========================================================================

    /**
     * Creates a Direct2D factory.
     *
     * @param arena arena for allocations
     * @return pointer to ID2D1Factory, or NULL on failure
     */
    public static MemorySegment createFactory(Arena arena) {
        try {
            // Allocate IID
            MemorySegment iid = arena.allocate(16);
            iid.copyFrom(MemorySegment.ofArray(IID_ID2D1Factory));

            // Allocate output pointer
            MemorySegment ppFactory = arena.allocate(ValueLayout.ADDRESS);

            int hr = (int) d2d1CreateFactory.invokeExact(
                    D2D1_FACTORY_TYPE_SINGLE_THREADED,
                    iid,
                    MemorySegment.NULL,
                    ppFactory
            );

            if (hr < 0) {
                System.err.println("D2D1CreateFactory failed: 0x" + Integer.toHexString(hr));
                return MemorySegment.NULL;
            }

            return ppFactory.get(ValueLayout.ADDRESS, 0);
        } catch (Throwable e) {
            throw new RuntimeException("D2D1CreateFactory failed", e);
        }
    }

    // ========================================================================
    // COM interface method calling helpers
    // ========================================================================

    /**
     * Gets a method pointer from a COM interface vtable.
     *
     * @param pInterface pointer to the interface (which points to vtable)
     * @param methodIndex index of the method in the vtable (0 = QueryInterface, etc.)
     * @return the method pointer
     */
    private static MemorySegment getVtableMethod(MemorySegment pInterface, int methodIndex) {
        // pInterface points to vtable pointer
        MemorySegment vtable = pInterface.get(ValueLayout.ADDRESS, 0).reinterpret(1024);
        // vtable[methodIndex] is the function pointer
        return vtable.get(ValueLayout.ADDRESS, methodIndex * 8L);
    }

    // ========================================================================
    // ID2D1Factory methods (vtable indices)
    // IUnknown: 0=QueryInterface, 1=AddRef, 2=Release
    // ID2D1Factory: 3=ReloadSystemMetrics, 4=GetDesktopDpi, ...
    //               10=CreateHwndRenderTarget
    // ========================================================================

    private static final int VTABLE_Factory_CreateHwndRenderTarget = 14;

    /**
     * Creates an HWND render target.
     *
     * @param pFactory ID2D1Factory pointer
     * @param hwnd the window handle
     * @param width initial width in pixels
     * @param height initial height in pixels
     * @param arena arena for allocations
     * @return pointer to ID2D1HwndRenderTarget, or NULL on failure
     */
    public static MemorySegment createHwndRenderTarget(MemorySegment pFactory, long hwnd, int width, int height, Arena arena) {
        try {
            // Set up render target properties
            MemorySegment rtProps = arena.allocate(D2D1_RENDER_TARGET_PROPERTIES);
            rtProps.set(ValueLayout.JAVA_INT, 0, D2D1_RENDER_TARGET_TYPE_DEFAULT);  // type
            rtProps.set(ValueLayout.JAVA_INT, 4, DXGI_FORMAT_UNKNOWN);              // pixelFormat.format
            rtProps.set(ValueLayout.JAVA_INT, 8, D2D1_ALPHA_MODE_UNKNOWN);          // pixelFormat.alphaMode
            rtProps.set(ValueLayout.JAVA_FLOAT, 12, 96.0f);                          // dpiX (96 = 1:1 pixel mapping)
            rtProps.set(ValueLayout.JAVA_FLOAT, 16, 96.0f);                          // dpiY (96 = 1:1 pixel mapping)
            rtProps.set(ValueLayout.JAVA_INT, 20, 0);                               // usage
            rtProps.set(ValueLayout.JAVA_INT, 24, 0);                               // minLevel

            // Set up HWND render target properties
            MemorySegment hwndProps = arena.allocate(24);  // HWND + SIZE_U + presentOptions + padding
            hwndProps.set(ValueLayout.ADDRESS, 0, MemorySegment.ofAddress(hwnd));   // hwnd
            hwndProps.set(ValueLayout.JAVA_INT, 8, width);                          // pixelSize.width
            hwndProps.set(ValueLayout.JAVA_INT, 12, height);                        // pixelSize.height
            hwndProps.set(ValueLayout.JAVA_INT, 16, D2D1_PRESENT_OPTIONS_NONE);     // presentOptions

            // Output pointer
            MemorySegment ppRenderTarget = arena.allocate(ValueLayout.ADDRESS);

            // Get the method from vtable
            MemorySegment methodPtr = getVtableMethod(pFactory.reinterpret(1024), VTABLE_Factory_CreateHwndRenderTarget);

            // Create method handle for this call
            MethodHandle createHwndRT = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,    // HRESULT
                            ValueLayout.ADDRESS,     // this (ID2D1Factory*)
                            ValueLayout.ADDRESS,     // renderTargetProperties
                            ValueLayout.ADDRESS,     // hwndRenderTargetProperties
                            ValueLayout.ADDRESS      // ppHwndRenderTarget
                    )
            );

            int hr = (int) createHwndRT.invokeExact(pFactory, rtProps, hwndProps, ppRenderTarget);

            if (hr < 0) {
                System.err.println("CreateHwndRenderTarget failed: 0x" + Integer.toHexString(hr));
                return MemorySegment.NULL;
            }

            return ppRenderTarget.get(ValueLayout.ADDRESS, 0);
        } catch (Throwable e) {
            throw new RuntimeException("CreateHwndRenderTarget failed", e);
        }
    }

    // ========================================================================
    // ID2D1RenderTarget methods (base for ID2D1HwndRenderTarget)
    // IUnknown: 0=QueryInterface, 1=AddRef, 2=Release
    // ID2D1Resource: 3=GetFactory
    // ID2D1RenderTarget: 4+=various render methods
    // ========================================================================

    // Key vtable indices for ID2D1RenderTarget
    private static final int VTABLE_RT_CreateSolidColorBrush = 8;
    private static final int VTABLE_RT_BeginDraw = 48;
    private static final int VTABLE_RT_EndDraw = 49;
    private static final int VTABLE_RT_Clear = 47;
    private static final int VTABLE_RT_DrawLine = 15;        // index 15 in vtable (after IUnknown + ID2D1Resource + RT methods 4-14)
    private static final int VTABLE_RT_DrawRectangle = 16;   // index 16
    private static final int VTABLE_RT_FillRectangle = 17;   // index 17
    private static final int VTABLE_RT_DrawText = 27;        // index 27
    private static final int VTABLE_RT_DrawTextLayout = 28;  // index 28

    // ID2D1HwndRenderTarget adds (after ID2D1RenderTarget's 53 methods ending at index 56):
    // 57: CheckWindowState, 58: Resize, 59: GetHwnd
    private static final int VTABLE_HwndRT_Resize = 58;

    /**
     * Calls BeginDraw on a render target.
     */
    public static void beginDraw(MemorySegment pRenderTarget) {
        try {
            MemorySegment methodPtr = getVtableMethod(pRenderTarget.reinterpret(1024), VTABLE_RT_BeginDraw);
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)
            );
            mh.invokeExact(pRenderTarget);
        } catch (Throwable e) {
            throw new RuntimeException("BeginDraw failed", e);
        }
    }

    /**
     * Calls EndDraw on a render target.
     *
     * @return HRESULT (check for D2DERR_RECREATE_TARGET)
     */
    public static int endDraw(MemorySegment pRenderTarget) {
        try {
            MemorySegment methodPtr = getVtableMethod(pRenderTarget.reinterpret(1024), VTABLE_RT_EndDraw);
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,   // HRESULT
                            ValueLayout.ADDRESS,    // this
                            ValueLayout.ADDRESS,    // tag1 (NULL)
                            ValueLayout.ADDRESS     // tag2 (NULL)
                    )
            );
            return (int) mh.invokeExact(pRenderTarget, MemorySegment.NULL, MemorySegment.NULL);
        } catch (Throwable e) {
            throw new RuntimeException("EndDraw failed", e);
        }
    }

    /**
     * Clears the render target to the specified color.
     *
     * @param pRenderTarget render target pointer
     * @param r red (0.0-1.0)
     * @param g green (0.0-1.0)
     * @param b blue (0.0-1.0)
     * @param a alpha (0.0-1.0)
     * @param arena arena for temporary allocations
     */
    public static void clear(MemorySegment pRenderTarget, float r, float g, float b, float a, Arena arena) {
        try {
            MemorySegment color = arena.allocate(D2D1_COLOR_F);
            color.set(ValueLayout.JAVA_FLOAT, 0, r);
            color.set(ValueLayout.JAVA_FLOAT, 4, g);
            color.set(ValueLayout.JAVA_FLOAT, 8, b);
            color.set(ValueLayout.JAVA_FLOAT, 12, a);

            MemorySegment methodPtr = getVtableMethod(pRenderTarget.reinterpret(1024), VTABLE_RT_Clear);
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS)
            );
            mh.invokeExact(pRenderTarget, color);
        } catch (Throwable e) {
            throw new RuntimeException("Clear failed", e);
        }
    }

    /**
     * Creates a solid color brush.
     *
     * @return pointer to ID2D1SolidColorBrush
     */
    public static MemorySegment createSolidColorBrush(MemorySegment pRenderTarget, float r, float g, float b, float a, Arena arena) {
        try {
            MemorySegment color = arena.allocate(D2D1_COLOR_F);
            color.set(ValueLayout.JAVA_FLOAT, 0, r);
            color.set(ValueLayout.JAVA_FLOAT, 4, g);
            color.set(ValueLayout.JAVA_FLOAT, 8, b);
            color.set(ValueLayout.JAVA_FLOAT, 12, a);

            MemorySegment ppBrush = arena.allocate(ValueLayout.ADDRESS);

            MemorySegment methodPtr = getVtableMethod(pRenderTarget.reinterpret(1024), VTABLE_RT_CreateSolidColorBrush);
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,   // HRESULT
                            ValueLayout.ADDRESS,    // this
                            ValueLayout.ADDRESS,    // color
                            ValueLayout.ADDRESS,    // brushProperties (NULL)
                            ValueLayout.ADDRESS     // ppBrush
                    )
            );

            int hr = (int) mh.invokeExact(pRenderTarget, color, MemorySegment.NULL, ppBrush);
            if (hr < 0) {
                System.err.println("CreateSolidColorBrush failed: 0x" + Integer.toHexString(hr));
                return MemorySegment.NULL;
            }

            return ppBrush.get(ValueLayout.ADDRESS, 0);
        } catch (Throwable e) {
            throw new RuntimeException("CreateSolidColorBrush failed", e);
        }
    }

    /**
     * Fills a rectangle.
     *
     * @param pRenderTarget render target
     * @param left left edge
     * @param top top edge
     * @param right right edge
     * @param bottom bottom edge
     * @param pBrush brush to use
     * @param arena arena for temporary allocations
     */
    public static void fillRectangle(MemorySegment pRenderTarget, float left, float top, float right, float bottom,
                                     MemorySegment pBrush, Arena arena) {
        try {
            MemorySegment rect = arena.allocate(D2D1_RECT_F);
            rect.set(ValueLayout.JAVA_FLOAT, 0, left);
            rect.set(ValueLayout.JAVA_FLOAT, 4, top);
            rect.set(ValueLayout.JAVA_FLOAT, 8, right);
            rect.set(ValueLayout.JAVA_FLOAT, 12, bottom);

            MemorySegment methodPtr = getVtableMethod(pRenderTarget.reinterpret(1024), VTABLE_RT_FillRectangle);
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS)
            );
            mh.invokeExact(pRenderTarget, rect, pBrush);
        } catch (Throwable e) {
            throw new RuntimeException("FillRectangle failed", e);
        }
    }

    /**
     * Draws a rectangle outline.
     *
     * @param strokeWidth line width
     * @param pStrokeStyle stroke style (can be NULL)
     */
    public static void drawRectangle(MemorySegment pRenderTarget, float left, float top, float right, float bottom,
                                     MemorySegment pBrush, float strokeWidth, MemorySegment pStrokeStyle, Arena arena) {
        try {
            MemorySegment rect = arena.allocate(D2D1_RECT_F);
            rect.set(ValueLayout.JAVA_FLOAT, 0, left);
            rect.set(ValueLayout.JAVA_FLOAT, 4, top);
            rect.set(ValueLayout.JAVA_FLOAT, 8, right);
            rect.set(ValueLayout.JAVA_FLOAT, 12, bottom);

            MemorySegment strokeStyle = (pStrokeStyle == null) ? MemorySegment.NULL : pStrokeStyle;

            MemorySegment methodPtr = getVtableMethod(pRenderTarget.reinterpret(1024), VTABLE_RT_DrawRectangle);
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.ofVoid(
                            ValueLayout.ADDRESS,    // this
                            ValueLayout.ADDRESS,    // rect
                            ValueLayout.ADDRESS,    // brush
                            ValueLayout.JAVA_FLOAT, // strokeWidth
                            ValueLayout.ADDRESS     // strokeStyle
                    )
            );
            mh.invokeExact(pRenderTarget, rect, pBrush, strokeWidth, strokeStyle);
        } catch (Throwable e) {
            throw new RuntimeException("DrawRectangle failed", e);
        }
    }

    /**
     * Draws a line.
     */
    public static void drawLine(MemorySegment pRenderTarget, float x1, float y1, float x2, float y2,
                                MemorySegment pBrush, float strokeWidth, MemorySegment pStrokeStyle, Arena arena) {
        try {
            MemorySegment p0 = arena.allocate(D2D1_POINT_2F);
            p0.set(ValueLayout.JAVA_FLOAT, 0, x1);
            p0.set(ValueLayout.JAVA_FLOAT, 4, y1);

            MemorySegment p1 = arena.allocate(D2D1_POINT_2F);
            p1.set(ValueLayout.JAVA_FLOAT, 0, x2);
            p1.set(ValueLayout.JAVA_FLOAT, 4, y2);

            MemorySegment strokeStyle = (pStrokeStyle == null) ? MemorySegment.NULL : pStrokeStyle;

            MemorySegment methodPtr = getVtableMethod(pRenderTarget.reinterpret(1024), VTABLE_RT_DrawLine);
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.ofVoid(
                            ValueLayout.ADDRESS,    // this
                            ValueLayout.ADDRESS,    // point0
                            ValueLayout.ADDRESS,    // point1
                            ValueLayout.ADDRESS,    // brush
                            ValueLayout.JAVA_FLOAT, // strokeWidth
                            ValueLayout.ADDRESS     // strokeStyle
                    )
            );
            mh.invokeExact(pRenderTarget, p0, p1, pBrush, strokeWidth, strokeStyle);
        } catch (Throwable e) {
            throw new RuntimeException("DrawLine failed", e);
        }
    }

    /**
     * Draws text using DirectWrite text format.
     *
     * @param pRenderTarget render target
     * @param text the text to draw
     * @param pTextFormat IDWriteTextFormat pointer
     * @param left layout rect left
     * @param top layout rect top
     * @param right layout rect right
     * @param bottom layout rect bottom
     * @param pBrush brush for text color
     * @param arena arena for temporary allocations
     */
    public static void drawText(MemorySegment pRenderTarget, String text, MemorySegment pTextFormat,
                                float left, float top, float right, float bottom,
                                MemorySegment pBrush, Arena arena) {
        try {
            // Convert text to wide string (UTF-16LE)
            MemorySegment textStr = arena.allocate((text.length() + 1) * 2L);
            for (int i = 0; i < text.length(); i++) {
                textStr.set(ValueLayout.JAVA_CHAR, i * 2L, text.charAt(i));
            }

            // Layout rect
            MemorySegment rect = arena.allocate(D2D1_RECT_F);
            rect.set(ValueLayout.JAVA_FLOAT, 0, left);
            rect.set(ValueLayout.JAVA_FLOAT, 4, top);
            rect.set(ValueLayout.JAVA_FLOAT, 8, right);
            rect.set(ValueLayout.JAVA_FLOAT, 12, bottom);

            MemorySegment methodPtr = getVtableMethod(pRenderTarget.reinterpret(1024), VTABLE_RT_DrawText);

            // void DrawText(
            //     const WCHAR *string,
            //     UINT32 stringLength,
            //     IDWriteTextFormat *textFormat,
            //     const D2D1_RECT_F *layoutRect,
            //     ID2D1Brush *defaultFillBrush,
            //     D2D1_DRAW_TEXT_OPTIONS options,  // 0 = none
            //     DWRITE_MEASURING_MODE measuringMode  // 0 = natural
            // )
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.ofVoid(
                            ValueLayout.ADDRESS,    // this
                            ValueLayout.ADDRESS,    // string
                            ValueLayout.JAVA_INT,   // stringLength
                            ValueLayout.ADDRESS,    // textFormat
                            ValueLayout.ADDRESS,    // layoutRect
                            ValueLayout.ADDRESS,    // brush
                            ValueLayout.JAVA_INT,   // options
                            ValueLayout.JAVA_INT    // measuringMode
                    )
            );
            mh.invokeExact(pRenderTarget, textStr, text.length(), pTextFormat, rect, pBrush, 0, 0);
        } catch (Throwable e) {
            throw new RuntimeException("DrawText failed", e);
        }
    }

    /**
     * Draws a pre-created text layout.
     * More efficient than drawText when drawing the same text repeatedly.
     *
     * @param pRenderTarget render target
     * @param pTextLayout IDWriteTextLayout pointer
     * @param x origin X
     * @param y origin Y
     * @param pBrush brush for text color
     * @param arena arena for temporary allocations
     */
    public static void drawTextLayout(MemorySegment pRenderTarget, MemorySegment pTextLayout,
                                       float x, float y, MemorySegment pBrush, Arena arena) {
        try {
            // Origin point (passed by value as D2D1_POINT_2F = 8 bytes)
            MemorySegment origin = arena.allocate(D2D1_POINT_2F);
            origin.set(ValueLayout.JAVA_FLOAT, 0, x);
            origin.set(ValueLayout.JAVA_FLOAT, 4, y);

            MemorySegment methodPtr = getVtableMethod(pRenderTarget.reinterpret(1024), VTABLE_RT_DrawTextLayout);

            // void DrawTextLayout(
            //     D2D1_POINT_2F origin,  // passed by value (8 bytes)
            //     IDWriteTextLayout *textLayout,
            //     ID2D1Brush *defaultFillBrush,
            //     D2D1_DRAW_TEXT_OPTIONS options  // 0 = none
            // )
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.ofVoid(
                            ValueLayout.ADDRESS,    // this
                            ValueLayout.ADDRESS,    // origin (D2D1_POINT_2F by value)
                            ValueLayout.ADDRESS,    // textLayout
                            ValueLayout.ADDRESS,    // brush
                            ValueLayout.JAVA_INT    // options
                    )
            );
            mh.invokeExact(pRenderTarget, origin, pTextLayout, pBrush, 0);
        } catch (Throwable e) {
            throw new RuntimeException("DrawTextLayout failed", e);
        }
    }

    /**
     * Resizes the render target (ID2D1HwndRenderTarget only).
     *
     * @return HRESULT
     */
    public static int resize(MemorySegment pHwndRenderTarget, int width, int height, Arena arena) {
        try {
            MemorySegment size = arena.allocate(D2D1_SIZE_U);
            size.set(ValueLayout.JAVA_INT, 0, width);
            size.set(ValueLayout.JAVA_INT, 4, height);

            MemorySegment methodPtr = getVtableMethod(pHwndRenderTarget.reinterpret(1024), VTABLE_HwndRT_Resize);
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS)
            );
            return (int) mh.invokeExact(pHwndRenderTarget, size);
        } catch (Throwable e) {
            throw new RuntimeException("Resize failed", e);
        }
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
            MemorySegment methodPtr = getVtableMethod(pInterface.reinterpret(1024), 2);  // Release is vtable[2]
            MethodHandle mh = LINKER.downcallHandle(
                    methodPtr,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS)
            );
            return (int) mh.invokeExact(pInterface);
        } catch (Throwable e) {
            throw new RuntimeException("Release failed", e);
        }
    }

    // ========================================================================
    // Utility methods
    // ========================================================================

    /**
     * Converts 0-255 RGB to D2D 0.0-1.0 float.
     */
    public static float toFloat(int colorComponent) {
        return colorComponent / 255.0f;
    }
}
