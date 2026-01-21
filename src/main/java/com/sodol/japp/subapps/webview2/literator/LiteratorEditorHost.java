package com.sodol.japp.subapps.webview2.literator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.webview2.DS_HostObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Host object exposed to JavaScript for editor operations.
 * JavaScript calls methods on this object synchronously.
 * All editing logic lives here; JavaScript only captures events and executes commands.
 */
public class LiteratorEditorHost {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper json = new ObjectMapper();

    private final LiteratorDocument document;
    private final DS_HostObject hostObject;

    // Current caret position (tracked from selectionchange events)
    private String caretElementId;
    private int caretOffset;

    // Latency tracking
    private long lastInputTime;

    public LiteratorEditorHost(LiteratorDocument document) {
        this.document = document;
        this.hostObject = new DS_HostObject("editor");
        registerMethods();
    }

    /**
     * Returns the DS_HostObject to register with WebView2.
     */
    public DS_HostObject getHostObject() {
        return hostObject;
    }

    /**
     * Returns the document model.
     */
    public LiteratorDocument getDocument() {
        return document;
    }

    private void registerMethods() {
        // handleInput(inputType, data, elementId, offset) -> JSON commands
        hostObject.addMethod("handleInput", args -> {
            lastInputTime = System.nanoTime();
            try {
                String inputType = getString(args, 0);
                String data = getString(args, 1);
                String elementId = getString(args, 2);
                int offset = getInt(args, 3);

                log.debug("handleInput: type={}, data='{}', element={}, offset={}",
                        inputType, data, elementId, offset);

                return processInput(inputType, data, elementId, offset);
            } catch (Exception e) {
                log.error("handleInput failed", e);
                return emptyCommands();
            }
        });

        // handleKeyDown(key, ctrl, shift, startId, startOffset, endId, endOffset) -> JSON commands
        hostObject.addMethod("handleKeyDown", args -> {
            lastInputTime = System.nanoTime();
            try {
                String key = getString(args, 0);
                boolean ctrl = getBoolean(args, 1);
                boolean shift = getBoolean(args, 2);
                String startId = getString(args, 3);
                int startOffset = getInt(args, 4);
                String endId = getString(args, 5);
                int endOffset = getInt(args, 6);

                log.debug("handleKeyDown: key={}, ctrl={}, shift={}, selection={}/{} to {}/{}",
                        key, ctrl, shift, startId, startOffset, endId, endOffset);

                return processKeyDown(key, ctrl, shift, startId, startOffset, endId, endOffset);
            } catch (Exception e) {
                log.error("handleKeyDown failed", e);
                return emptyCommands();
            }
        });

        // handleSelectionChange(startId, startOffset, endId, endOffset) -> void
        hostObject.addMethod("handleSelectionChange", args -> {
            try {
                String startId = getString(args, 0);
                int startOffset = getInt(args, 1);
                String endId = getString(args, 2);
                int endOffset = getInt(args, 3);

                // Track caret position (collapsed selection = caret)
                if (startId != null && startId.equals(endId) && startOffset == endOffset) {
                    caretElementId = startId;
                    caretOffset = startOffset;
                }

                // if (log.isTraceEnabled()) {
                //     log.trace("selectionChange: {}/{} to {}/{}", startId, startOffset, endId, endOffset);
                // }
            } catch (Exception e) {
                log.error("handleSelectionChange failed", e);
            }
            return null;
        });

        // getDocumentHtml() -> HTML string
        hostObject.addMethod("getDocumentHtml", args -> {
            return document.toBodyHtml();
        });

        // getLatencyNanos() -> long (for measuring round-trip time)
        hostObject.addMethod("getLatencyNanos", args -> {
            return System.nanoTime() - lastInputTime;
        });

        log.info("LiteratorEditorHost methods registered");
    }

    // ========== Input Processing ==========

    private String processInput(String inputType, String data, String elementId, int offset) {
        return switch (inputType) {
            case "insertText" -> insertText(data, elementId, offset);
            case "insertParagraph" -> insertParagraph(elementId, offset);
            case "deleteContentBackward" -> deleteBackward(elementId, offset);
            case "deleteContentForward" -> deleteForward(elementId, offset);
            default -> {
                log.warn("Unhandled inputType: {}", inputType);
                yield emptyCommands();
            }
        };
    }

    private String insertText(String text, String elementId, int offset) {
        if (text == null || text.isEmpty()) {
            return emptyCommands();
        }

        LiteratorParagraph para = document.getParagraph(elementId);
        if (para == null) {
            log.warn("insertText: unknown element {}", elementId);
            return emptyCommands();
        }

        // Insert text into document model
        para.insertText(offset, text);

        // Generate commands for JavaScript
        ObjectNode response = json.createObjectNode();
        ArrayNode commands = response.putArray("commands");

        // Update paragraph text in DOM
        ObjectNode setTextCmd = commands.addObject();
        setTextCmd.put("type", "setText");
        setTextCmd.put("elementId", para.id);
        setTextCmd.put("text", para.text);

        // Position caret after inserted text
        ObjectNode setCaretCmd = commands.addObject();
        setCaretCmd.put("type", "setCaret");
        setCaretCmd.put("elementId", para.id);
        setCaretCmd.put("offset", offset + text.length());

        return response.toString();
    }

    private String insertParagraph(String elementId, int offset) {
        LiteratorParagraph para = document.getParagraph(elementId);
        if (para == null) {
            log.warn("insertParagraph: unknown element {}", elementId);
            return emptyCommands();
        }

        // Split the paragraph at cursor position
        LiteratorParagraph newPara = document.splitParagraph(elementId, offset);
        if (newPara == null) {
            return emptyCommands();
        }

        ObjectNode response = json.createObjectNode();
        ArrayNode commands = response.putArray("commands");

        // Update original paragraph text
        ObjectNode setTextCmd = commands.addObject();
        setTextCmd.put("type", "setText");
        setTextCmd.put("elementId", para.id);
        setTextCmd.put("text", para.text);

        // Create new paragraph element
        ObjectNode createCmd = commands.addObject();
        createCmd.put("type", "createElement");
        createCmd.put("tag", "p");
        createCmd.put("id", newPara.id);
        createCmd.put("text", newPara.text);
        createCmd.put("afterId", para.id);

        // Position caret at start of new paragraph
        ObjectNode setCaretCmd = commands.addObject();
        setCaretCmd.put("type", "setCaret");
        setCaretCmd.put("elementId", newPara.id);
        setCaretCmd.put("offset", 0);

        return response.toString();
    }

    private String deleteBackward(String elementId, int offset) {
        LiteratorParagraph para = document.getParagraph(elementId);
        if (para == null) {
            log.warn("deleteBackward: unknown element {}", elementId);
            return emptyCommands();
        }

        ObjectNode response = json.createObjectNode();
        ArrayNode commands = response.putArray("commands");

        if (offset > 0) {
            // Delete character before cursor
            para.deleteText(offset - 1, offset);

            ObjectNode setTextCmd = commands.addObject();
            setTextCmd.put("type", "setText");
            setTextCmd.put("elementId", para.id);
            setTextCmd.put("text", para.text);

            ObjectNode setCaretCmd = commands.addObject();
            setCaretCmd.put("type", "setCaret");
            setCaretCmd.put("elementId", para.id);
            setCaretCmd.put("offset", offset - 1);
        } else {
            // At start of paragraph - merge with previous
            int paraIndex = document.getParagraphIndex(elementId);
            if (paraIndex > 0) {
                LiteratorParagraph prevPara = document.getParagraphAt(paraIndex - 1);
                int mergeOffset = prevPara.text.length();

                LiteratorParagraph merged = document.mergeWithPrevious(elementId);
                if (merged != null) {
                    // Remove current paragraph from DOM
                    ObjectNode removeCmd = commands.addObject();
                    removeCmd.put("type", "removeElement");
                    removeCmd.put("elementId", elementId);

                    // Update previous paragraph text
                    ObjectNode setTextCmd = commands.addObject();
                    setTextCmd.put("type", "setText");
                    setTextCmd.put("elementId", merged.id);
                    setTextCmd.put("text", merged.text);

                    // Position caret at merge point
                    ObjectNode setCaretCmd = commands.addObject();
                    setCaretCmd.put("type", "setCaret");
                    setCaretCmd.put("elementId", merged.id);
                    setCaretCmd.put("offset", mergeOffset);
                }
            }
            // If first paragraph, do nothing
        }

        return response.toString();
    }

    private String deleteForward(String elementId, int offset) {
        LiteratorParagraph para = document.getParagraph(elementId);
        if (para == null) {
            log.warn("deleteForward: unknown element {}", elementId);
            return emptyCommands();
        }

        ObjectNode response = json.createObjectNode();
        ArrayNode commands = response.putArray("commands");

        if (offset < para.text.length()) {
            // Delete character after cursor
            para.deleteText(offset, offset + 1);

            ObjectNode setTextCmd = commands.addObject();
            setTextCmd.put("type", "setText");
            setTextCmd.put("elementId", para.id);
            setTextCmd.put("text", para.text);

            // Caret stays at same position
            ObjectNode setCaretCmd = commands.addObject();
            setCaretCmd.put("type", "setCaret");
            setCaretCmd.put("elementId", para.id);
            setCaretCmd.put("offset", offset);
        } else {
            // At end of paragraph - merge with next
            LiteratorParagraph merged = document.mergeWithNext(elementId);
            if (merged != null) {
                int nextIndex = document.getParagraphIndex(elementId) + 1;
                // Actually we need the ID of the removed paragraph - but mergeWithNext
                // removes it already. Let me fix this...

                // For now, regenerate entire body (not ideal for performance)
                // TODO: Track removed paragraph ID in mergeWithNext
                ObjectNode regenCmd = commands.addObject();
                regenCmd.put("type", "regenerateBody");
                regenCmd.put("html", document.toBodyHtml());

                ObjectNode setCaretCmd = commands.addObject();
                setCaretCmd.put("type", "setCaret");
                setCaretCmd.put("elementId", para.id);
                setCaretCmd.put("offset", offset);
            }
        }

        return response.toString();
    }

    // ========== Key Down Processing ==========

    private String processKeyDown(String key, boolean ctrl, boolean shift,
                                   String startId, int startOffset, String endId, int endOffset) {
        if (!ctrl) {
            return emptyCommands();
        }

        return switch (key.toLowerCase()) {
            case "b" -> toggleFormat(InlineFormat.FormatType.BOLD, startId, startOffset, endId, endOffset);
            case "i" -> toggleFormat(InlineFormat.FormatType.ITALIC, startId, startOffset, endId, endOffset);
            default -> emptyCommands();
        };
    }

    private String toggleFormat(InlineFormat.FormatType type, String startId, int startOffset,
                                 String endId, int endOffset) {
        // For POC: only handle single-paragraph selection
        if (!startId.equals(endId)) {
            log.warn("toggleFormat: cross-paragraph selection not yet supported");
            return emptyCommands();
        }

        LiteratorParagraph para = document.getParagraph(startId);
        if (para == null) {
            return emptyCommands();
        }

        // Check if selection is already formatted
        var existingFormats = para.getFormatsInRange(startOffset, endOffset)
                .stream()
                .filter(f -> f.type == type)
                .toList();

        ObjectNode response = json.createObjectNode();
        ArrayNode commands = response.putArray("commands");

        if (existingFormats.isEmpty() && startOffset < endOffset) {
            // No existing format - add one
            String formatId = document.generateId();
            InlineFormat fmt = new InlineFormat(formatId, startOffset, endOffset, type);
            para.addFormat(fmt);
            log.debug("Added {} format id={} at {}-{}", type, formatId, startOffset, endOffset);
        } else {
            // Has format - remove it (toggle off)
            for (var fmt : existingFormats) {
                para.removeFormat(fmt.id);
                log.debug("Removed {} format id={}", type, fmt.id);
            }
        }

        // Regenerate paragraph HTML (includes formatting)
        ObjectNode regenCmd = commands.addObject();
        regenCmd.put("type", "setInnerHtml");
        regenCmd.put("elementId", para.id);
        regenCmd.put("html", generateParagraphInnerHtml(para));

        // Restore selection
        ObjectNode setSelCmd = commands.addObject();
        setSelCmd.put("type", "setSelection");
        setSelCmd.put("startId", startId);
        setSelCmd.put("startOffset", startOffset);
        setSelCmd.put("endId", endId);
        setSelCmd.put("endOffset", endOffset);

        return response.toString();
    }

    /**
     * Generates inner HTML for a paragraph (content without the <p> wrapper).
     * Handles overlapping formats (e.g., bold AND italic on same range).
     */
    private String generateParagraphInnerHtml(LiteratorParagraph para) {
        if (para.formats.isEmpty()) {
            return para.text.isEmpty() ? "<br>" : escapeHtml(para.text);
        }

        // Build list of format boundaries
        record Boundary(int offset, boolean isStart, InlineFormat format) {}
        java.util.List<Boundary> boundaries = new java.util.ArrayList<>();
        for (InlineFormat fmt : para.formats) {
            boundaries.add(new Boundary(fmt.start, true, fmt));
            boundaries.add(new Boundary(fmt.end, false, fmt));
        }
        // Sort: by offset, then ends before starts at same offset
        boundaries.sort((a, b) -> {
            int cmp = Integer.compare(a.offset, b.offset);
            if (cmp != 0) return cmp;
            return Boolean.compare(a.isStart, b.isStart);
        });

        // Build HTML with proper nesting
        StringBuilder sb = new StringBuilder();
        int pos = 0;
        java.util.Deque<InlineFormat> openTags = new java.util.ArrayDeque<>();

        for (Boundary b : boundaries) {
            // Output text up to this boundary
            if (b.offset > pos && pos < para.text.length()) {
                int end = Math.min(b.offset, para.text.length());
                sb.append(escapeHtml(para.text.substring(pos, end)));
                pos = end;
            }

            if (b.isStart) {
                // Open tag
                sb.append(String.format("<%s id=\"%s\">", b.format.getTagName(), b.format.id));
                openTags.push(b.format);
            } else {
                // Close tag - handle proper nesting
                if (!openTags.isEmpty() && openTags.peek() == b.format) {
                    sb.append(String.format("</%s>", b.format.getTagName()));
                    openTags.pop();
                } else {
                    // Complex nesting - close all, then reopen
                    java.util.List<InlineFormat> toReopen = new java.util.ArrayList<>();
                    while (!openTags.isEmpty()) {
                        InlineFormat top = openTags.pop();
                        sb.append(String.format("</%s>", top.getTagName()));
                        if (top != b.format) {
                            toReopen.add(top);
                        }
                    }
                    // Reopen in reverse order
                    java.util.Collections.reverse(toReopen);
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

        return sb.toString();
    }

    private String escapeHtml(String text) {
        return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    // ========== Helpers ==========

    private String emptyCommands() {
        return "{\"commands\":[]}";
    }

    private String getString(Object[] args, int index) {
        if (index >= args.length || args[index] == null) return null;
        return args[index].toString();
    }

    private int getInt(Object[] args, int index) {
        if (index >= args.length || args[index] == null) return 0;
        if (args[index] instanceof Number n) return n.intValue();
        try {
            return Integer.parseInt(args[index].toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private boolean getBoolean(Object[] args, int index) {
        if (index >= args.length || args[index] == null) return false;
        if (args[index] instanceof Boolean b) return b;
        return "true".equalsIgnoreCase(args[index].toString());
    }
}
