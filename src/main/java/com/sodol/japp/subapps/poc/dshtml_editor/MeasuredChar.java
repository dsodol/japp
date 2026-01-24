package com.sodol.japp.subapps.poc.dshtml_editor;

import com.sodol.japp.ui.DS_Canvas;

/**
 * A character with measured dimensions and style information.
 * Output of measurement stage, input to word wrap.
 */
public class MeasuredChar {
    public final char codepoint;
    public final int width;
    public final int ascent;
    public final int descent;
    public final int externalLeading;
    public final DS_Canvas.FontRef font;
    public final boolean bold;
    public final boolean italic;

    public MeasuredChar(char codepoint, int width, int ascent, int descent, int externalLeading,
                        DS_Canvas.FontRef font, boolean bold, boolean italic) {
        this.codepoint = codepoint;
        this.width = width;
        this.ascent = ascent;
        this.descent = descent;
        this.externalLeading = externalLeading;
        this.font = font;
        this.bold = bold;
        this.italic = italic;
    }

    /**
     * Check if this character is a space (word boundary for wrapping).
     */
    public boolean isSpace() {
        return codepoint == ' ';
    }

    @Override
    public String toString() {
        return "MeasuredChar['" + codepoint + "' w=" + width + " asc=" + ascent + " desc=" + descent + " lead=" + externalLeading + "]";
    }
}
