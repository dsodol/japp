package com.sodol.japp.subapps.webview2.literator;

import java.util.ArrayList;
import java.util.List;

/**
 * Represents a paragraph in the Literator document.
 * Contains plain text and a list of inline formats (bold/italic ranges).
 */
public class LiteratorParagraph {

    /** Unique ID for this paragraph (e.g., "p1", "aB3x") */
    public String id;

    /** Plain text content (no HTML tags) */
    public String text;

    /** Inline formats applied to ranges within the text */
    public List<InlineFormat> formats;

    public LiteratorParagraph(String id, String text) {
        this.id = id;
        this.text = text;
        this.formats = new ArrayList<>();
    }

    public LiteratorParagraph(String id) {
        this(id, "");
    }

    /**
     * Inserts text at the given offset.
     * Adjusts all format ranges that start at or after the offset.
     */
    public void insertText(int offset, String inserted) {
        if (offset < 0) offset = 0;
        if (offset > text.length()) offset = text.length();

        // Update text
        text = text.substring(0, offset) + inserted + text.substring(offset);

        // Adjust format ranges
        int insertLen = inserted.length();
        for (InlineFormat fmt : formats) {
            if (fmt.start >= offset) {
                fmt.start += insertLen;
                fmt.end += insertLen;
            } else if (fmt.end > offset) {
                // Insertion inside format - extend it
                fmt.end += insertLen;
            }
        }
    }

    /**
     * Deletes text from start (inclusive) to end (exclusive).
     * Adjusts all format ranges accordingly.
     */
    public void deleteText(int start, int end) {
        if (start < 0) start = 0;
        if (end > text.length()) end = text.length();
        if (start >= end) return;

        int deleteLen = end - start;

        // Update text
        text = text.substring(0, start) + text.substring(end);

        // Adjust format ranges
        List<InlineFormat> toRemove = new ArrayList<>();
        for (InlineFormat fmt : formats) {
            if (fmt.end <= start) {
                // Format is before deletion - no change
            } else if (fmt.start >= end) {
                // Format is after deletion - shift left
                fmt.start -= deleteLen;
                fmt.end -= deleteLen;
            } else if (fmt.start >= start && fmt.end <= end) {
                // Format is entirely within deletion - remove it
                toRemove.add(fmt);
            } else if (fmt.start < start && fmt.end > end) {
                // Deletion is inside format - shrink it
                fmt.end -= deleteLen;
            } else if (fmt.start < start && fmt.end <= end) {
                // Format overlaps deletion start - truncate end
                fmt.end = start;
            } else if (fmt.start >= start && fmt.end > end) {
                // Format overlaps deletion end - truncate start
                fmt.start = start;
                fmt.end -= deleteLen;
            }
        }
        formats.removeAll(toRemove);

        // Remove empty formats
        formats.removeIf(fmt -> fmt.start >= fmt.end);
    }

    /**
     * Gets all formats of a specific type that contain the given offset.
     */
    public List<InlineFormat> getFormatsAt(int offset, InlineFormat.FormatType type) {
        List<InlineFormat> result = new ArrayList<>();
        for (InlineFormat fmt : formats) {
            if (fmt.type == type && fmt.contains(offset)) {
                result.add(fmt);
            }
        }
        return result;
    }

    /**
     * Gets all formats that overlap the given range.
     */
    public List<InlineFormat> getFormatsInRange(int start, int end) {
        List<InlineFormat> result = new ArrayList<>();
        for (InlineFormat fmt : formats) {
            if (fmt.overlaps(start, end)) {
                result.add(fmt);
            }
        }
        return result;
    }

    /**
     * Adds a format to the paragraph.
     */
    public void addFormat(InlineFormat format) {
        formats.add(format);
    }

    /**
     * Removes a format by ID.
     */
    public void removeFormat(String formatId) {
        formats.removeIf(fmt -> fmt.id.equals(formatId));
    }

    /**
     * Returns the length of the text.
     */
    public int length() {
        return text.length();
    }

    @Override
    public String toString() {
        return String.format("Paragraph[id=%s len=%d formats=%d]", id, text.length(), formats.size());
    }
}
