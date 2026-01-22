package com.sodol.japp.subapps.poc.literator.dom_batch_tree.old;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Extends DOMBatchTree with formatted source representation.
 * Maintains a list of formatted lines that update incrementally as the tree mutates.
 */
public class FormattedDOMTree extends DOMBatchTree {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final List<Line> lines = new ArrayList<>();
    protected final Map<String, LineRange> elementToLines = new HashMap<>();
    protected int indentSize = 4;
    protected Runnable onUpdate;

    public FormattedDOMTree(Consumer<String> jsCallback) {
        super(jsCallback);
        buildInitialFormatting();
    }

    // === Public accessors ===

    public List<Line> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public LineRange getLineRange(String elementId) {
        return elementToLines.get(elementId);
    }

    public int getLineCount() {
        return lines.size();
    }

    public int getIndentSize() {
        return indentSize;
    }

    public void setIndentSize(int indentSize) {
        this.indentSize = indentSize;
    }

    public void setOnUpdate(Runnable onUpdate) {
        this.onUpdate = onUpdate;
    }

    // === Override record methods ===

    @Override
    void recordCreate(BaseElement element, BaseElement parent, int childIndex) {
        super.recordCreate(element, parent, childIndex);

        int indentLevel = computeIndentLevel(element);
        List<Line> elementLines = formatElement(element, indentLevel);

        int insertionPoint = findInsertionPoint(parent, childIndex);
        insertLinesAt(insertionPoint, elementLines, element.getId());

        // if (log.isTraceEnabled()) {
        //     log.trace("recordCreate: {} lines for element {} at line {}",
        //             elementLines.size(), element.getId(), insertionPoint);
        // }
        notifyUpdate();
    }

    @Override
    void recordRemove(BaseElement element, BaseElement formerParent) {
        super.recordRemove(element, formerParent);

        LineRange range = elementToLines.get(element.getId());
        if (range == null) {
            log.warn("recordRemove: no line range for element {}", element.getId());
            return;
        }

        removeLinesRange(range.startLine, range.endLine, element);

        // if (log.isTraceEnabled()) {
        //     log.trace("recordRemove: removed lines {}-{} for element {}",
        //             range.startLine, range.endLine, element.getId());
        // }
        notifyUpdate();
    }

    @Override
    void recordSetAttribute(BaseElement element, String name, String value) {
        super.recordSetAttribute(element, name, value);

        LineRange range = elementToLines.get(element.getId());
        if (range == null) {
            log.warn("recordSetAttribute: no line range for element {}", element.getId());
            return;
        }

        // Regenerate the opening tag line (first line of the range)
        int indentLevel = computeIndentLevel(element);
        Line newOpenTag = formatOpeningTag(element, indentLevel);
        lines.set(range.startLine, newOpenTag);

        // if (log.isTraceEnabled()) {
        //     log.trace("recordSetAttribute: regenerated line {} for element {}.{}",
        //             range.startLine, element.getId(), name);
        // }
        notifyUpdate();
    }

    @Override
    void recordRemoveAttribute(BaseElement element, String name) {
        super.recordRemoveAttribute(element, name);

        LineRange range = elementToLines.get(element.getId());
        if (range == null) {
            log.warn("recordRemoveAttribute: no line range for element {}", element.getId());
            return;
        }

        // Regenerate the opening tag line
        int indentLevel = computeIndentLevel(element);
        Line newOpenTag = formatOpeningTag(element, indentLevel);
        lines.set(range.startLine, newOpenTag);

        // if (log.isTraceEnabled()) {
        //     log.trace("recordRemoveAttribute: regenerated line {} for element {}.-{}",
        //             range.startLine, element.getId(), name);
        // }
        notifyUpdate();
    }

    @Override
    void recordSetText(BaseElement element, String text) {
        super.recordSetText(element, text);

        LineRange range = elementToLines.get(element.getId());
        if (range == null) {
            log.warn("recordSetText: no line range for element {}", element.getId());
            return;
        }

        // Find and remove existing CONTENT lines (between OPEN_TAG and CLOSE_TAG)
        int contentStart = range.startLine + 1;
        int contentEnd = range.endLine - 1;
        int oldContentCount = Math.max(0, contentEnd - contentStart + 1);

        // Count existing content lines
        int actualOldContentCount = 0;
        for (int i = contentStart; i <= contentEnd && i < lines.size(); i++) {
            if (lines.get(i).getType() == LineType.CONTENT) {
                actualOldContentCount++;
            } else {
                break; // Hit a child element's OPEN_TAG
            }
        }

        // Generate new content lines
        int indentLevel = computeIndentLevel(element) + 1; // content is indented one more
        List<Line> newContentLines = formatTextContent(element.getId(), text, indentLevel);

        // Remove old content lines
        if (actualOldContentCount > 0) {
            for (int i = 0; i < actualOldContentCount; i++) {
                lines.remove(contentStart);
            }
            // Shift ranges down
            shiftRangesForRemove(contentStart, actualOldContentCount, element.getId());
        }

        // Insert new content lines
        if (!newContentLines.isEmpty()) {
            lines.addAll(contentStart, newContentLines);
            // Shift ranges up
            shiftRangesForInsert(contentStart, newContentLines.size(), element.getId());
        }

        // Update this element's range
        int delta = newContentLines.size() - actualOldContentCount;
        range.endLine += delta;

        // if (log.isTraceEnabled()) {
        //     log.trace("recordSetText: element {} content lines {} -> {}, delta={}",
        //             element.getId(), actualOldContentCount, newContentLines.size(), delta);
        // }
        notifyUpdate();
    }

    // === Browser-sync notifications (update line view, no changeLog) ===

    @Override
    void notifyTextInsert(BaseElement element, int offset, String text) {
        updateLinesForElement(element);
        notifyUpdate();
    }

    @Override
    void notifyTextDelete(BaseElement element, int offset, int length) {
        updateLinesForElement(element);
        notifyUpdate();
    }

    /**
     * Updates line representation for an element based on its current textContent.
     * Used by both recordSetText (after recording) and notify methods (without recording).
     */
    private void updateLinesForElement(BaseElement element) {
        LineRange range = elementToLines.get(element.getId());
        if (range == null) {
            return;
        }

        // Find and remove existing CONTENT lines (between OPEN_TAG and CLOSE_TAG)
        int contentStart = range.startLine + 1;
        int contentEnd = range.endLine - 1;

        // Count existing content lines
        int actualOldContentCount = 0;
        for (int i = contentStart; i <= contentEnd && i < lines.size(); i++) {
            if (lines.get(i).getType() == LineType.CONTENT) {
                actualOldContentCount++;
            } else {
                break; // Hit a child element's OPEN_TAG
            }
        }

        // Generate new content lines from current textContent
        int indentLevel = computeIndentLevel(element) + 1;
        String text = element.getTextContent().toString();
        List<Line> newContentLines = formatTextContent(element.getId(), text, indentLevel);

        // Remove old content lines
        if (actualOldContentCount > 0) {
            for (int i = 0; i < actualOldContentCount; i++) {
                lines.remove(contentStart);
            }
            shiftRangesForRemove(contentStart, actualOldContentCount, element.getId());
        }

        // Insert new content lines
        if (!newContentLines.isEmpty()) {
            lines.addAll(contentStart, newContentLines);
            shiftRangesForInsert(contentStart, newContentLines.size(), element.getId());
        }

        // Update this element's range
        int delta = newContentLines.size() - actualOldContentCount;
        range.endLine += delta;
    }

    // === Formatting methods ===

    protected void buildInitialFormatting() {
        lines.clear();
        elementToLines.clear();

        // Format root (html) and its children recursively
        BaseElement root = getRoot();
        List<Line> rootLines = formatElement(root, 0);
        lines.addAll(rootLines);
        registerElementLines(root, 0, rootLines.size() - 1);

        log.debug("buildInitialFormatting: {} total lines", lines.size());
    }

    protected List<Line> formatElement(BaseElement element, int indentLevel) {
        List<Line> result = new ArrayList<>();

        // Opening tag
        result.add(formatOpeningTag(element, indentLevel));

        // Text content (if any)
        StringBuffer textBuf = element.getTextContent();
        if (textBuf.length() > 0) {
            result.addAll(formatTextContent(element.getId(), textBuf.toString(), indentLevel + 1));
        }

        // Children
        for (BaseElement child : element.getChildren()) {
            result.addAll(formatElement(child, indentLevel + 1));
        }

        // Closing tag
        result.add(formatClosingTag(element, indentLevel));

        return result;
    }

    protected Line formatOpeningTag(BaseElement element, int indentLevel) {
        Line line = new Line(element.getId(), LineType.OPEN_TAG, indentLevel);

        // <tagName
        line.addRun("<" + element.getTagName(), SyntaxStyle.TAG);

        // id attribute (stored separately in BaseElement)
        String id = element.getId();
        if (id != null) {
            line.addRun(" id=", SyntaxStyle.ATTR_NAME);
            line.addRun("\"" + escapeAttrValue(id) + "\"", SyntaxStyle.ATTR_VALUE);
        }

        // other attributes
        Map<String, String> attrs = element.getAttributes();
        for (Map.Entry<String, String> attr : attrs.entrySet()) {
            line.addRun(" " + attr.getKey() + "=", SyntaxStyle.ATTR_NAME);
            line.addRun("\"" + escapeAttrValue(attr.getValue()) + "\"", SyntaxStyle.ATTR_VALUE);
        }

        // >
        line.addRun(">", SyntaxStyle.TAG);

        return line;
    }

    protected List<Line> formatTextContent(String elementId, String text, int indentLevel) {
        List<Line> result = new ArrayList<>();

        if (text == null || text.isEmpty()) {
            return result;
        }

        // Find content bounds (skip leading/trailing newlines)
        int contentStart = 0;
        int contentEnd = text.length();

        while (contentStart < contentEnd && text.charAt(contentStart) == '\n') {
            contentStart++;
        }
        while (contentEnd > contentStart && text.charAt(contentEnd - 1) == '\n') {
            contentEnd--;
        }

        if (contentStart >= contentEnd) {
            return result;
        }

        // Create one Line per text line, storing offsets into the original StringBuffer
        int start = contentStart;
        while (start < contentEnd) {
            int end = text.indexOf('\n', start);
            if (end < 0 || end > contentEnd) {
                end = contentEnd;
            }

            result.add(new Line(elementId, LineType.CONTENT, indentLevel, start, end));
            start = end + 1;  // skip newline
        }

        return result;
    }

    protected Line formatClosingTag(BaseElement element, int indentLevel) {
        Line line = new Line(element.getId(), LineType.CLOSE_TAG, indentLevel);
        line.addRun("</" + element.getTagName() + ">", SyntaxStyle.TAG);
        return line;
    }

    // === Line management ===

    protected int findInsertionPoint(BaseElement parent, int childIndex) {
        if (parent == null) {
            return lines.size();
        }

        LineRange parentRange = elementToLines.get(parent.getId());
        if (parentRange == null) {
            return lines.size();
        }

        // If this is the first child, insert after parent's opening tag and content
        if (childIndex == 0) {
            // Find where parent's content ends (skip CONTENT lines after OPEN_TAG)
            int pos = parentRange.startLine + 1;
            while (pos < parentRange.endLine && lines.get(pos).getType() == LineType.CONTENT
                    && lines.get(pos).getElementId().equals(parent.getId())) {
                pos++;
            }
            return pos;
        }

        // Otherwise, insert after the previous sibling's closing tag
        List<BaseElement> children = parent.getChildren();
        if (childIndex > 0 && childIndex <= children.size()) {
            BaseElement prevSibling = children.get(childIndex - 1);
            LineRange prevRange = elementToLines.get(prevSibling.getId());
            if (prevRange != null) {
                return prevRange.endLine + 1;
            }
        }

        // Fallback: before parent's closing tag
        return parentRange.endLine;
    }

    protected void insertLinesAt(int position, List<Line> newLines, String elementId) {
        if (newLines.isEmpty()) {
            return;
        }

        int count = newLines.size();

        // Shift existing ranges
        shiftRangesForInsert(position, count, elementId);

        // Insert lines
        lines.addAll(position, newLines);

        // Register new element's range
        elementToLines.put(elementId, new LineRange(position, position + count - 1));

        // Also register any nested elements
        registerNestedElements(newLines, position);
    }

    protected void removeLinesRange(int start, int end, BaseElement element) {
        int count = end - start + 1;

        // Unregister this element and its descendants
        unregisterElementAndDescendants(element);

        // Remove lines
        for (int i = 0; i < count; i++) {
            lines.remove(start);
        }

        // Shift ranges
        shiftRangesForRemove(start, count, element.getId());
    }

    protected void shiftRangesForInsert(int fromLine, int delta, String excludeElementId) {
        for (Map.Entry<String, LineRange> entry : elementToLines.entrySet()) {
            if (entry.getKey().equals(excludeElementId)) {
                continue;
            }
            LineRange range = entry.getValue();
            if (range.startLine >= fromLine) {
                range.startLine += delta;
                range.endLine += delta;
            } else if (range.endLine >= fromLine) {
                // Parent element grows
                range.endLine += delta;
            }
        }
    }

    protected void shiftRangesForRemove(int fromLine, int count, String excludeElementId) {
        for (Map.Entry<String, LineRange> entry : elementToLines.entrySet()) {
            if (entry.getKey().equals(excludeElementId)) {
                continue;
            }
            LineRange range = entry.getValue();
            if (range.startLine >= fromLine + count) {
                range.startLine -= count;
                range.endLine -= count;
            } else if (range.endLine >= fromLine) {
                // Parent element shrinks
                range.endLine -= count;
            }
        }
    }

    protected void registerElementLines(BaseElement element, int start, int end) {
        elementToLines.put(element.getId(), new LineRange(start, end));

        // Register children recursively by finding their lines
        for (BaseElement child : element.getChildren()) {
            // Find child's range by scanning lines
            for (int i = start + 1; i <= end; i++) {
                Line line = lines.get(i);
                if (line.getElementId().equals(child.getId()) && line.getType() == LineType.OPEN_TAG) {
                    // Find the child's closing tag
                    int childEnd = findClosingTagLine(child.getId(), i, end);
                    registerElementLines(child, i, childEnd);
                    break;
                }
            }
        }
    }

    protected void registerNestedElements(List<Line> newLines, int basePosition) {
        // Collect unique element IDs from lines (excluding the main element which is already registered)
        Map<String, Integer> elementFirstLine = new HashMap<>();
        Map<String, Integer> elementLastLine = new HashMap<>();

        for (int i = 0; i < newLines.size(); i++) {
            Line line = newLines.get(i);
            String eid = line.getElementId();
            if (!elementFirstLine.containsKey(eid)) {
                elementFirstLine.put(eid, basePosition + i);
            }
            elementLastLine.put(eid, basePosition + i);
        }

        // Register each element (main element already registered by caller)
        for (Map.Entry<String, Integer> entry : elementFirstLine.entrySet()) {
            String eid = entry.getKey();
            if (!elementToLines.containsKey(eid)) {
                elementToLines.put(eid, new LineRange(entry.getValue(), elementLastLine.get(eid)));
            }
        }
    }

    protected int findClosingTagLine(String elementId, int startSearch, int endSearch) {
        for (int i = startSearch; i <= endSearch; i++) {
            Line line = lines.get(i);
            if (line.getElementId().equals(elementId) && line.getType() == LineType.CLOSE_TAG) {
                return i;
            }
        }
        return endSearch;
    }

    protected void unregisterElementAndDescendants(BaseElement element) {
        elementToLines.remove(element.getId());
        for (BaseElement child : element.getChildren()) {
            unregisterElementAndDescendants(child);
        }
    }

    protected int computeIndentLevel(BaseElement element) {
        int level = 0;
        BaseElement current = element.getParent();
        while (current != null) {
            level++;
            current = current.getParent();
        }
        return level;
    }

    // === Escaping ===

    protected String escapeAttrValue(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                    .replace("\"", "&quot;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;");
    }

    protected String escapeText(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("&", "&amp;")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;");
    }

    // === Notification ===

    protected void notifyUpdate() {
        if (onUpdate != null) {
            onUpdate.run();
        }
    }
}
