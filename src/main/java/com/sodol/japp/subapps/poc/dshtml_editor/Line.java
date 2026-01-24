package com.sodol.japp.subapps.poc.dshtml_editor;

import java.util.List;

/**
 * A laid-out line of text ready for rendering.
 *
 * <p>Does NOT store Y position — Y is computed at render time by
 * accumulating heights through the block hierarchy. This allows
 * editing one block without invalidating positions in other blocks.
 */
public class Line {
    public final int height;       // maxAscent + maxDescent
    public final int maxAscent;    // Largest ascent in this line (for baseline calculation)
    public final int spacingAfter; // Space after this line before next line
    public final List<Char> chars;

    public Line(int height, int maxAscent, int spacingAfter, List<Char> chars) {
        this.height = height;
        this.maxAscent = maxAscent;
        this.spacingAfter = spacingAfter;
        this.chars = chars;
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
        return "Line[h=" + height + " spacing=" + spacingAfter + " \"" + getText() + "\"]";
    }
}
