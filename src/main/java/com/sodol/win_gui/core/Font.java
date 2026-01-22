package com.sodol.win_gui.core;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sodol.win_gui.ffm.Windows_h;

/**
 * Native font resource wrapper (HFONT).
 * Created from FontData, must be disposed when no longer needed.
 */
public class Font {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final FontData data;
    private final MemorySegment hFont;
    private boolean disposed = false;

    /**
     * Create a font from FontData.
     * The font is created immediately via CreateFontW.
     */
    public Font(FontData data, Arena arena) {
        this.data = data;
        this.hFont = createNativeFont(data, arena);
        log.trace("Font created: {}", data);
    }

    private static MemorySegment createNativeFont(FontData data, Arena arena) {
        // Create font name as wide string
        MemorySegment fontNameSeg = arena.allocateFrom(data.name(), StandardCharsets.UTF_16LE);
        MemorySegment fontNameZ = arena.allocate(fontNameSeg.byteSize() + 2);
        fontNameZ.copyFrom(fontNameSeg);

        // CreateFontW parameters:
        // height: negative value means point size (Windows converts to pixels)
        // width: 0 = auto
        // escapement, orientation: 0
        // weight: 400=normal, 700=bold
        // italic, underline, strikeout: boolean as int
        // charset: 0 = DEFAULT_CHARSET
        // outPrecision, clipPrecision: 0
        // quality: 5 = CLEARTYPE_QUALITY
        // pitchAndFamily: 0
        // faceName: font name

        return Windows_h.CreateFontW(
            -data.size(),           // height (negative for point size)
            0,                      // width (auto)
            0,                      // escapement
            0,                      // orientation
            data.weight(),          // weight
            data.italic() ? 1 : 0,  // italic
            data.underline() ? 1 : 0, // underline
            data.strikeout() ? 1 : 0, // strikeout
            0,                      // charset (DEFAULT_CHARSET)
            0,                      // outPrecision
            0,                      // clipPrecision
            5,                      // quality (CLEARTYPE_QUALITY)
            0,                      // pitchAndFamily
            fontNameZ               // faceName
        );
    }

    /**
     * Get the native HFONT handle.
     */
    public MemorySegment handle() {
        return hFont;
    }

    /**
     * Get the FontData this font was created from.
     */
    public FontData getData() {
        return data;
    }

    /**
     * Check if this font has been disposed.
     */
    public boolean isDisposed() {
        return disposed;
    }

    /**
     * Dispose the native font resource.
     * After this, the font handle is invalid.
     */
    public void dispose() {
        if (disposed) {
            return;
        }
        if (hFont != null && hFont.address() != 0) {
            Windows_h.DeleteObject(hFont);
            log.trace("Font disposed: {}", data);
        }
        disposed = true;
    }
}
