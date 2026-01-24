package com.sodol.japp.subapps.poc.dshtml_editor;

import java.util.List;

/**
 * A laid-out line of text ready for rendering.
 * Has Y position and contains positioned characters.
 */
public class Line {
    public final int y;            // Top of line box (pixels from document top)
    public final int height;       // maxAscent + maxDescent
    public final int maxAscent;    // Largest ascent in this line (for baseline calculation)
    public final int spacingAfter; // Space after this line before next line
    public final List<Char> chars;

    public Line(int y, int height, int maxAscent, int spacingAfter, List<Char> chars) {
        this.y = y;
        this.height = height;
        this.maxAscent = maxAscent;
        this.spacingAfter = spacingAfter;
        this.chars = chars;
    }

    /**
     * Get the baseline Y position (for text rendering).
     * Text should be drawn at (x, baseline) with TA_BASELINE alignment.
     */
    public int getBaseline() {
        return y + maxAscent;
    }

    /**
     * Get the width of this line (rightmost character edge).
     */
    public int getWidth() {
        if (chars.isEmpty()) {
            return 0;
        }
        Char last = chars.get(chars.size() - 1);
        return last.x + last.width;
    }

    /**
     * Get the text content of this line.
     */
    public String getText() {
        StringBuilder sb = new StringBuilder(chars.size());
        for (Char c : chars) {
            sb.append(c.codepoint);
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return "Line[y=" + y + " h=" + height + " spacing=" + spacingAfter + " \"" + getText() + "\"]";
    }
}
