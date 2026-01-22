package com.sodol.win_gui.dialogs;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sodol.win_gui.core.FontData;
import com.sodol.win_gui.core.WinWindow;
import com.sodol.win_gui.ffm.comdlg32.comdlg32_wrapper_h;
import com.sodol.win_gui.ffm.comdlg32.tagCHOOSEFONTW;
import com.sodol.win_gui.ffm.comdlg32.tagLOGFONTW;

/**
 * Font selection dialog using Windows ChooseFontW API.
 * Uses jextract-generated FFM bindings from comdlg32.dll.
 */
public class FontDialog {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // LOGFONTW constants
    private static final int LF_FACESIZE = 32;  // chars

    /**
     * Show font dialog and return selected FontData, or null if cancelled.
     */
    public static FontData show(WinWindow owner, FontData initialFont) {
        try (Arena arena = Arena.ofConfined()) {
            // Allocate LOGFONTW using jextract-generated struct
            MemorySegment logFont = tagLOGFONTW.allocate(arena);

            // Initialize LOGFONTW from initialFont
            if (initialFont != null) {
                // Height: negative for point size
                tagLOGFONTW.lfHeight(logFont, -initialFont.size());
                // Weight
                tagLOGFONTW.lfWeight(logFont, initialFont.weight());
                // Italic
                tagLOGFONTW.lfItalic(logFont, (byte) (initialFont.italic() ? 1 : 0));
                // Underline
                tagLOGFONTW.lfUnderline(logFont, (byte) (initialFont.underline() ? 1 : 0));
                // StrikeOut
                tagLOGFONTW.lfStrikeOut(logFont, (byte) (initialFont.strikeout() ? 1 : 0));

                // Font name (wide string into lfFaceName array)
                String name = initialFont.name();
                MemorySegment faceNameSlice = tagLOGFONTW.lfFaceName(logFont);
                for (int i = 0; i < Math.min(name.length(), LF_FACESIZE - 1); i++) {
                    faceNameSlice.setAtIndex(java.lang.foreign.ValueLayout.JAVA_SHORT, i, (short) name.charAt(i));
                }
            }

            // Allocate CHOOSEFONTW using jextract-generated struct
            MemorySegment chooseFont = tagCHOOSEFONTW.allocate(arena);

            // Fill CHOOSEFONTW using generated setters
            tagCHOOSEFONTW.lStructSize(chooseFont, (int) tagCHOOSEFONTW.sizeof());
            tagCHOOSEFONTW.hwndOwner(chooseFont, owner.hwnd());
            tagCHOOSEFONTW.hDC(chooseFont, MemorySegment.NULL);
            tagCHOOSEFONTW.lpLogFont(chooseFont, logFont);

            // Flags: CF_SCREENFONTS | CF_INITTOLOGFONTSTRUCT | CF_EFFECTS
            int flags = comdlg32_wrapper_h.CF_SCREENFONTS()
                      | comdlg32_wrapper_h.CF_INITTOLOGFONTSTRUCT()
                      | comdlg32_wrapper_h.CF_EFFECTS();
            tagCHOOSEFONTW.Flags(chooseFont, flags);

            // Call ChooseFontW using jextract-generated binding
            int result = comdlg32_wrapper_h.ChooseFontW(chooseFont);

            if (result == 0) {
                log.debug("Font dialog cancelled");
                return null;
            }

            // Extract selected font from LOGFONTW using generated getters
            int height = tagLOGFONTW.lfHeight(logFont);
            int weight = tagLOGFONTW.lfWeight(logFont);
            boolean italic = tagLOGFONTW.lfItalic(logFont) != 0;
            boolean underline = tagLOGFONTW.lfUnderline(logFont) != 0;
            boolean strikeout = tagLOGFONTW.lfStrikeOut(logFont) != 0;

            // Read font name from lfFaceName array
            StringBuilder nameBuilder = new StringBuilder();
            MemorySegment faceNameSlice = tagLOGFONTW.lfFaceName(logFont);
            for (int i = 0; i < LF_FACESIZE; i++) {
                short c = faceNameSlice.getAtIndex(java.lang.foreign.ValueLayout.JAVA_SHORT, i);
                if (c == 0) break;
                nameBuilder.append((char) c);
            }
            String fontName = nameBuilder.toString();

            // Get actual point size from iPointSize field (in 1/10 points)
            int iPointSize = tagCHOOSEFONTW.iPointSize(chooseFont);
            int pointSize = iPointSize > 0 ? iPointSize / 10 : Math.abs(height);

            FontData selected = new FontData(fontName, pointSize, weight, italic, underline, strikeout);
            log.debug("Font selected: {}", selected);
            return selected;

        } catch (Throwable e) {
            log.error("Error showing font dialog", e);
            return null;
        }
    }
}
