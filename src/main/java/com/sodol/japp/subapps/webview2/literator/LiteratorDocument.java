package com.sodol.japp.subapps.webview2.literator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.*;

/**
 * Represents a Literator document - a sequence of paragraphs.
 * All document operations go through this class; the browser only renders.
 */
public class LiteratorDocument {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Characters used for ID generation: a-z, A-Z, 0-9 */
    private static final String ID_CHARS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int ID_LENGTH = 4;
    private static final Random random = new Random();

    /** Ordered list of paragraphs */
    private final List<LiteratorParagraph> paragraphs = new ArrayList<>();

    /** Set of all IDs in use (paragraphs + inline formats) */
    private final Set<String> usedIds = new HashSet<>();

    /**
     * Creates an empty document with one empty paragraph.
     */
    public LiteratorDocument() {
        // Start with one empty paragraph
        LiteratorParagraph p = new LiteratorParagraph(generateId(), "");
        paragraphs.add(p);
        log.debug("Created new document with paragraph id={}", p.id);
    }

    /**
     * Generates a unique 4-character ID.
     */
    public String generateId() {
        String id;
        int attempts = 0;
        do {
            StringBuilder sb = new StringBuilder(ID_LENGTH);
            for (int i = 0; i < ID_LENGTH; i++) {
                sb.append(ID_CHARS.charAt(random.nextInt(ID_CHARS.length())));
            }
            id = sb.toString();
            attempts++;
            if (attempts > 1000) {
                throw new RuntimeException("Failed to generate unique ID after 1000 attempts");
            }
        } while (usedIds.contains(id));

        usedIds.add(id);
        return id;
    }

    /**
     * Registers an existing ID (e.g., when loading from HTML).
     */
    public void registerExistingId(String id) {
        usedIds.add(id);
    }

    // ========== Paragraph Operations ==========

    /**
     * Gets a paragraph by ID.
     */
    public LiteratorParagraph getParagraph(String id) {
        for (LiteratorParagraph p : paragraphs) {
            if (p.id.equals(id)) return p;
        }
        return null;
    }

    /**
     * Gets the index of a paragraph.
     */
    public int getParagraphIndex(String id) {
        for (int i = 0; i < paragraphs.size(); i++) {
            if (paragraphs.get(i).id.equals(id)) return i;
        }
        return -1;
    }

    /**
     * Gets the paragraph at a given index.
     */
    public LiteratorParagraph getParagraphAt(int index) {
        if (index < 0 || index >= paragraphs.size()) return null;
        return paragraphs.get(index);
    }

    /**
     * Gets the number of paragraphs.
     */
    public int getParagraphCount() {
        return paragraphs.size();
    }

    /**
     * Gets all paragraphs (read-only view).
     */
    public List<LiteratorParagraph> getParagraphs() {
        return Collections.unmodifiableList(paragraphs);
    }

    /**
     * Creates a new paragraph after the specified paragraph.
     * Returns the new paragraph.
     */
    public LiteratorParagraph createParagraphAfter(String afterId) {
        int index = getParagraphIndex(afterId);
        if (index < 0) {
            log.warn("Cannot create paragraph after unknown id={}", afterId);
            return null;
        }

        LiteratorParagraph newPara = new LiteratorParagraph(generateId(), "");
        paragraphs.add(index + 1, newPara);
        log.debug("Created paragraph id={} after id={}", newPara.id, afterId);
        return newPara;
    }

    /**
     * Splits a paragraph at the given offset.
     * Text after the offset moves to a new paragraph.
     * Returns the new paragraph (or null if offset is at end).
     */
    public LiteratorParagraph splitParagraph(String paraId, int offset) {
        LiteratorParagraph para = getParagraph(paraId);
        if (para == null) {
            log.warn("Cannot split unknown paragraph id={}", paraId);
            return null;
        }

        // If at end, just create empty paragraph
        if (offset >= para.text.length()) {
            return createParagraphAfter(paraId);
        }

        // Split the text
        String textBefore = para.text.substring(0, offset);
        String textAfter = para.text.substring(offset);

        // Create new paragraph with text after
        LiteratorParagraph newPara = createParagraphAfter(paraId);
        if (newPara == null) return null;

        newPara.text = textAfter;
        para.text = textBefore;

        // Move formats that are entirely after the split point
        List<InlineFormat> toMove = new ArrayList<>();
        for (InlineFormat fmt : para.formats) {
            if (fmt.start >= offset) {
                // Entirely after - move to new paragraph
                fmt.start -= offset;
                fmt.end -= offset;
                toMove.add(fmt);
            } else if (fmt.end > offset) {
                // Split format: truncate in original, create new in new paragraph
                InlineFormat newFmt = new InlineFormat(
                        generateId(), 0, fmt.end - offset, fmt.type);
                newPara.formats.add(newFmt);
                fmt.end = offset;
            }
        }
        para.formats.removeAll(toMove);
        newPara.formats.addAll(toMove);

        log.debug("Split paragraph id={} at offset={}, new id={}", paraId, offset, newPara.id);
        return newPara;
    }

    /**
     * Merges a paragraph with the previous one.
     * Returns the merged paragraph, or null if no previous paragraph.
     */
    public LiteratorParagraph mergeWithPrevious(String paraId) {
        int index = getParagraphIndex(paraId);
        if (index <= 0) {
            log.debug("Cannot merge first paragraph with previous");
            return null;
        }

        LiteratorParagraph prev = paragraphs.get(index - 1);
        LiteratorParagraph curr = paragraphs.get(index);

        int prevLen = prev.text.length();

        // Append current text to previous
        prev.text += curr.text;

        // Move formats from current to previous, adjusting offsets
        for (InlineFormat fmt : curr.formats) {
            fmt.start += prevLen;
            fmt.end += prevLen;
            prev.formats.add(fmt);
        }

        // Remove current paragraph
        paragraphs.remove(index);
        usedIds.remove(curr.id);

        log.debug("Merged paragraph id={} into id={}", curr.id, prev.id);
        return prev;
    }

    /**
     * Merges a paragraph with the next one.
     * Returns the merged paragraph, or null if no next paragraph.
     */
    public LiteratorParagraph mergeWithNext(String paraId) {
        int index = getParagraphIndex(paraId);
        if (index < 0 || index >= paragraphs.size() - 1) {
            log.debug("Cannot merge last paragraph with next");
            return null;
        }

        String nextId = paragraphs.get(index + 1).id;
        return mergeWithPrevious(nextId);
    }

    /**
     * Removes a paragraph by ID.
     */
    public void removeParagraph(String id) {
        int index = getParagraphIndex(id);
        if (index < 0) return;

        LiteratorParagraph para = paragraphs.remove(index);
        usedIds.remove(para.id);
        for (InlineFormat fmt : para.formats) {
            usedIds.remove(fmt.id);
        }

        // Ensure at least one paragraph exists
        if (paragraphs.isEmpty()) {
            paragraphs.add(new LiteratorParagraph(generateId(), ""));
        }

        log.debug("Removed paragraph id={}", id);
    }

    // ========== HTML Serialization ==========

    /**
     * Serializes the document to HTML (body content only).
     */
    public String toBodyHtml() {
        StringBuilder sb = new StringBuilder();
        for (LiteratorParagraph para : paragraphs) {
            sb.append(paragraphToHtml(para));
            sb.append("\n");
        }
        return sb.toString();
    }

    /**
     * Serializes a single paragraph to HTML.
     */
    private String paragraphToHtml(LiteratorParagraph para) {
        if (para.formats.isEmpty()) {
            // No formatting - simple case
            // Empty paragraphs need <br> to be clickable/focusable
            String content = para.text.isEmpty() ? "<br>" : escapeHtml(para.text);
            return String.format("<p id=\"%s\">%s</p>", para.id, content);
        }

        // Build list of format boundaries
        record Boundary(int offset, boolean isStart, InlineFormat format) {}
        List<Boundary> boundaries = new ArrayList<>();
        for (InlineFormat fmt : para.formats) {
            boundaries.add(new Boundary(fmt.start, true, fmt));
            boundaries.add(new Boundary(fmt.end, false, fmt));
        }
        // Sort: by offset, then ends before starts at same offset
        boundaries.sort((a, b) -> {
            int cmp = Integer.compare(a.offset, b.offset);
            if (cmp != 0) return cmp;
            // Ends before starts (false < true)
            return Boolean.compare(a.isStart, b.isStart);
        });

        // Build HTML with proper nesting
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("<p id=\"%s\">", para.id));

        int pos = 0;
        Deque<InlineFormat> openTags = new ArrayDeque<>();

        for (Boundary b : boundaries) {
            // Output text up to this boundary
            if (b.offset > pos) {
                sb.append(escapeHtml(para.text.substring(pos, b.offset)));
                pos = b.offset;
            }

            if (b.isStart) {
                // Open tag
                sb.append(String.format("<%s id=\"%s\">", b.format.getTagName(), b.format.id));
                openTags.push(b.format);
            } else {
                // Close tag - may need to close and reopen for proper nesting
                if (!openTags.isEmpty() && openTags.peek() == b.format) {
                    sb.append(String.format("</%s>", b.format.getTagName()));
                    openTags.pop();
                } else {
                    // Complex nesting - close all, then reopen
                    List<InlineFormat> toReopen = new ArrayList<>();
                    while (!openTags.isEmpty()) {
                        InlineFormat top = openTags.pop();
                        sb.append(String.format("</%s>", top.getTagName()));
                        if (top != b.format) {
                            toReopen.add(top);
                        }
                    }
                    // Reopen in reverse order
                    Collections.reverse(toReopen);
                    for (InlineFormat fmt : toReopen) {
                        sb.append(String.format("<%s id=\"%s\">", fmt.getTagName(), fmt.id));
                        openTags.push(fmt);
                    }
                }
            }
        }

        // Output remaining text
        if (pos < para.text.length()) {
            sb.append(escapeHtml(para.text.substring(pos)));
        }

        // Close any remaining open tags
        while (!openTags.isEmpty()) {
            InlineFormat fmt = openTags.pop();
            sb.append(String.format("</%s>", fmt.getTagName()));
        }

        sb.append("</p>");
        return sb.toString();
    }

    /**
     * Escapes HTML special characters.
     */
    private String escapeHtml(String text) {
        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    /**
     * Creates a full HTML document.
     */
    public String toFullHtml() {
        return """
                <!DOCTYPE html>
                <html>
                <head>
                  <meta charset="UTF-8">
                  <title>Literator Document</title>
                </head>
                <body contenteditable="true" id="editor">
                %s</body>
                </html>
                """.formatted(toBodyHtml());
    }

    // ========== Debug ==========

    @Override
    public String toString() {
        return String.format("LiteratorDocument[paragraphs=%d, ids=%d]",
                paragraphs.size(), usedIds.size());
    }

    /**
     * Dumps document structure for debugging.
     */
    public String dump() {
        StringBuilder sb = new StringBuilder();
        sb.append("LiteratorDocument:\n");
        for (int i = 0; i < paragraphs.size(); i++) {
            LiteratorParagraph p = paragraphs.get(i);
            sb.append(String.format("  [%d] id=%s text=\"%s\" formats=%d\n",
                    i, p.id, p.text.length() > 50 ? p.text.substring(0, 50) + "..." : p.text,
                    p.formats.size()));
            for (InlineFormat fmt : p.formats) {
                sb.append(String.format("       %s\n", fmt));
            }
        }
        return sb.toString();
    }
}
