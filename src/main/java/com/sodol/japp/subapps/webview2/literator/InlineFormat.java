package com.sodol.japp.subapps.webview2.literator;

/**
 * Represents an inline format (bold or italic) applied to a range within a paragraph.
 * Each format corresponds to a DOM element (strong or em) with a unique ID.
 */
public class InlineFormat {

    public enum FormatType {
        BOLD,   // <strong>
        ITALIC  // <em>
    }

    /** Unique ID for the DOM element (e.g., "s1" for <strong id="s1">) */
    public String id;

    /** Start offset in the paragraph's text (inclusive) */
    public int start;

    /** End offset in the paragraph's text (exclusive) */
    public int end;

    /** Format type (BOLD or ITALIC) */
    public FormatType type;

    public InlineFormat(String id, int start, int end, FormatType type) {
        this.id = id;
        this.start = start;
        this.end = end;
        this.type = type;
    }

    /**
     * Returns the HTML tag name for this format type.
     */
    public String getTagName() {
        return switch (type) {
            case BOLD -> "strong";
            case ITALIC -> "em";
        };
    }

    /**
     * Returns the length of the formatted range.
     */
    public int length() {
        return end - start;
    }

    /**
     * Checks if this format contains the given offset.
     */
    public boolean contains(int offset) {
        return offset >= start && offset < end;
    }

    /**
     * Checks if this format overlaps with another range.
     */
    public boolean overlaps(int rangeStart, int rangeEnd) {
        return start < rangeEnd && end > rangeStart;
    }

    @Override
    public String toString() {
        return String.format("InlineFormat[%s id=%s %d-%d]", type, id, start, end);
    }
}
