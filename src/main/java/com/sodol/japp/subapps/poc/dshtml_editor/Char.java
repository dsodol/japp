package com.sodol.japp.subapps.poc.dshtml_editor;

import com.sodol.japp.subapps.poc.dshtml_editor.blocks.TextBlock;
import com.sodol.japp.ui.DS_Canvas;

/**
 * A positioned character ready for rendering.
 * Has absolute X position within its line.
 */
public class Char {
    public final char codepoint;
    public final int x;           // X position within line
    public final int width;
    public final int ascent;
    public final int descent;
    public final DS_Canvas.FontRef font;
    public final boolean bold;
    public final boolean italic;
    public final TextBlock owner;  // back-reference for debugging/traceability

    public Char(char codepoint, int x, int width, int ascent, int descent,
                DS_Canvas.FontRef font, boolean bold, boolean italic, TextBlock owner) {
        this.codepoint = codepoint;
        this.x = x;
        this.width = width;
        this.ascent = ascent;
        this.descent = descent;
        this.font = font;
        this.bold = bold;
        this.italic = italic;
        this.owner = owner;
    }

    /**
     * Create from MeasuredChar with position and owner.
     */
    public static Char fromMeasured(MeasuredChar mc, int x, TextBlock owner) {
        return new Char(mc.codepoint, x, mc.width, mc.ascent, mc.descent,
                mc.font, mc.bold, mc.italic, owner);
    }

    @Override
    public String toString() {
        return "Char['" + codepoint + "' x=" + x + " w=" + width + "]";
    }
}
