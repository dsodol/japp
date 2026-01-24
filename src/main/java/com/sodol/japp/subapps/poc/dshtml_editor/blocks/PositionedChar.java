package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.japp.ui.DS_Canvas;

/**
 * A character with full position (x, y) for rendering.
 *
 * <p>Each TextBlock owns a list of PositionedChars after layout.
 * The SoftParagraphBlock computes positions during word wrap
 * and assigns them back to the TextBlocks.
 */
public class PositionedChar {

    public final char codepoint;
    public final int x;           // X position (absolute within soft paragraph)
    public final int y;           // Y position (baseline)
    public final int width;
    public final int ascent;
    public final int descent;
    public final DS_Canvas.FontRef font;

    public PositionedChar(char codepoint, int x, int y, int width,
                          int ascent, int descent, DS_Canvas.FontRef font) {
        this.codepoint = codepoint;
        this.x = x;
        this.y = y;
        this.width = width;
        this.ascent = ascent;
        this.descent = descent;
        this.font = font;
    }

    @Override
    public String toString() {
        return "PositionedChar['" + codepoint + "' x=" + x + " y=" + y + " w=" + width + "]";
    }
}
