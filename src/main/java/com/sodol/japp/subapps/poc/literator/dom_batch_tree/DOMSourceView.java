package com.sodol.japp.subapps.poc.literator.dom_batch_tree;

import com.sodol.japp.ui.MonoSpaceFontTextRenderer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.Map;

/**
 * Renders DOM tree as formatted source code.
 *
 * No global line list. Renders directly from tree structure.
 * Line counts derived from structure (List.size(), traversal).
 */
public class DOMSourceView extends MonoSpaceFontTextRenderer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final int INDENT_SIZE = 4;

    protected DOMBatchTree tree;
    protected Color tagColor;
    protected Color attrNameColor;
    protected Color attrValueColor;
    protected Color textColor;
    protected Color selectionBgColor;
    protected Color selectionFgColor;

    public DOMSourceView(Composite parent, int style) {
        super(parent, style);
        setFontData(new FontData("Consolas", 10, SWT.NORMAL));
        setContentSize(80, 25);
        setBackgroundColor(getDisplay().getSystemColor(SWT.COLOR_WHITE));
        setGutterVisible(true);
        setGridVisible(true);
        setCaretBlinking(false);
        setCaretWidth(4);
        setCaretColor(255, 0, 0);

        tagColor = getDisplay().getSystemColor(SWT.COLOR_DARK_BLUE);
        attrNameColor = getDisplay().getSystemColor(SWT.COLOR_DARK_RED);
        attrValueColor = getDisplay().getSystemColor(SWT.COLOR_DARK_GREEN);
        textColor = getDisplay().getSystemColor(SWT.COLOR_BLACK);
        selectionBgColor = new Color(getDisplay(), 0, 0, 255);
        selectionFgColor = new Color(getDisplay(), 255, 255, 255);
    }

    public void setTree(DOMBatchTree tree) {
        this.tree = tree;
        if (tree != null) {
            tree.setOnContentChanged(this::onTreeChanged);
        }
        updateContentSize();
        redraw();
    }

    private void onTreeChanged() {
        updateContentSize();
        redraw();
    }

    public DOMBatchTree getTree() {
        return tree;
    }

    // Selection state
    private String selectionElementId;
    private int selectionStart;
    private int selectionEnd;

    private boolean isInSelection(String elementId, int charIndex) {
        if (selectionElementId == null) return false;
        if (selectionStart == selectionEnd) return false;
        if (!selectionElementId.equals(elementId)) return false;
        return charIndex >= selectionStart && charIndex < selectionEnd;
    }

    public void setSelection(String elementId, int start, int end) {
        this.selectionElementId = elementId;
        this.selectionStart = Math.min(start, end);
        this.selectionEnd = Math.max(start, end);

        if (log.isTraceEnabled()) {
            log.trace("setSelection: elementId={}, start={}, end={}", elementId, selectionStart, selectionEnd);
        }

        if (tree == null || elementId == null) {
            log.trace("setSelection: tree or elementId is null, disabling caret");
            setCaretEnabled(false);
            redraw();
            return;
        }

        BaseElement element = tree.getElementById(elementId);
        if (element == null) {
            log.trace("setSelection: element not found in tree for id={}", elementId);
            setCaretEnabled(false);
            redraw();
            return;
        }

        // Find the row for this element's content
        int row = findElementContentRow(elementId);
        if (row < 0) {
            log.trace("setSelection: row not found for elementId={}", elementId);
            setCaretEnabled(false);
            redraw();
            return;
        }

        int indent = computeIndentLevel(element);
        int baseCol = (indent + 1) * INDENT_SIZE;

        if (selectionStart == selectionEnd) {
            // Collapsed selection - show caret
            setCaretEnabled(true);
            setCaretPosition(baseCol + selectionStart, row);
            log.trace("setSelection: collapsed, caret at row={}, col={}", row, baseCol + selectionStart);
        } else {
            // Range selection - hide caret, will draw selection in paint
            setCaretEnabled(false);
            log.trace("setSelection: range selection, caret disabled, row={}", row);
        }

        ensureVisible(row, baseCol + selectionStart);
        redraw();
    }

    public void setCaretPosition(String elementId, int offset) {
        setSelection(elementId, offset, offset);
    }

    private int findElementContentRow(String elementId) {
        if (tree == null) return -1;
        FindRowContext ctx = new FindRowContext(elementId);
        findRowInElement(tree.getRoot(), 0, ctx);
        return ctx.foundRow;
    }

    private void findRowInElement(BaseElement element, int currentRow, FindRowContext ctx) {
        if (ctx.foundRow >= 0) return;  // already found

        // TextNode: no open/close tags
        if (element.isTextNode()) {
            if (element.getId() != null && element.getId().equals(ctx.targetId)) {
                ctx.foundRow = currentRow;  // first content line (or the empty line)
            }
            // TextNode line count is handled by getOwnLineCount() override
            return;
        }

        // Open tag
        currentRow++;

        // Content lines - check if this is our element
        if (element.getId() != null && element.getId().equals(ctx.targetId)) {
            if (!element.getContentLines().isEmpty()) {
                ctx.foundRow = currentRow;  // first content line
                return;
            }
        }
        currentRow += element.getContentLines().size();

        // Children
        for (BaseElement child : element.getChildren()) {
            if (ctx.foundRow >= 0) return;
            findRowInElement(child, currentRow, ctx);
            currentRow += child.getSubtreeLineCount();
        }

        // Close tag
        currentRow++;
    }

    private static class FindRowContext {
        String targetId;
        int foundRow = -1;
        FindRowContext(String targetId) { this.targetId = targetId; }
    }

    private int computeIndentLevel(BaseElement element) {
        int level = 0;
        BaseElement current = element.getParent();
        while (current != null) {
            level++;
            current = current.getParent();
        }
        return level;
    }

    private void updateContentSize() {
        if (tree == null) {
            setContentSize(80, 25);
            return;
        }
        int rows = tree.getTotalLineCount();
        int maxCols = computeMaxLineWidth();
        setContentSize(Math.max(80, maxCols + 10), Math.max(25, rows));
    }

    private int computeMaxLineWidth() {
        if (tree == null) return 80;
        return computeMaxWidthInElement(tree.getRoot(), 0);
    }

    private int computeMaxWidthInElement(BaseElement element, int indent) {
        int maxWidth = 0;

        // TextNode: just content width, no tags
        if (element.isTextNode()) {
            for (StringBuffer line : element.getContentLines()) {
                int contentWidth = indent * INDENT_SIZE + line.length();
                maxWidth = Math.max(maxWidth, contentWidth);
            }
            return maxWidth;
        }

        // Open tag width
        int openTagWidth = indent * INDENT_SIZE + computeOpenTagWidth(element);
        maxWidth = Math.max(maxWidth, openTagWidth);

        // Content lines width
        for (StringBuffer line : element.getContentLines()) {
            int contentWidth = (indent + 1) * INDENT_SIZE + line.length();
            maxWidth = Math.max(maxWidth, contentWidth);
        }

        // Children
        for (BaseElement child : element.getChildren()) {
            int childMax = computeMaxWidthInElement(child, indent + 1);
            maxWidth = Math.max(maxWidth, childMax);
        }

        // Close tag width
        int closeTagWidth = indent * INDENT_SIZE + computeCloseTagWidth(element);
        maxWidth = Math.max(maxWidth, closeTagWidth);

        return maxWidth;
    }

    private int computeOpenTagWidth(BaseElement element) {
        int width = 1;  // <
        width += element.getTagName().length();

        for (Map.Entry<String, String> attr : element.getAttributes().entrySet()) {
            width += 1 + attr.getKey().length() + 1 + 1 + attr.getValue().length() + 1;
        }

        width += 1;  // >
        return width;
    }

    private int computeCloseTagWidth(BaseElement element) {
        return 2 + element.getTagName().length() + 1;  // </ + tagName + >
    }

    @Override
    protected void paint(Event event) {
        super.paint(event);

        if (tree == null) return;

        int firstRow = getFirstVisibleRow();
        int lastRow = getLastVisibleRow();

        // Render tree, tracking current row
        RenderContext ctx = new RenderContext(firstRow, lastRow);
        renderElement(tree.getRoot(), 0, ctx);

        drawCaret();
    }

    /**
     * Render an element and its subtree.
     * Returns the row after the last rendered row.
     */
    private void renderElement(BaseElement element, int indent, RenderContext ctx) {
        // TextNode: render content only, no tags
        if (element.isTextNode()) {
            renderTextNode(element, indent, ctx);
            return;
        }

        // Open tag
        if (ctx.isVisible()) {
            renderOpenTag(element, indent, ctx.currentRow);
        }
        ctx.currentRow++;

        // Content lines
        List<StringBuffer> contentLines = element.getContentLines();
        for (StringBuffer line : contentLines) {
            if (ctx.isVisible()) {
                renderContentLine(element, line, indent + 1, ctx.currentRow);
            }
            ctx.currentRow++;
        }

        // Children
        for (BaseElement child : element.getChildren()) {
            // Check if we can skip this subtree entirely
            int subtreeLines = child.getSubtreeLineCount();
            if (ctx.currentRow + subtreeLines <= ctx.firstRow) {
                // Entire subtree is before visible region, skip
                ctx.currentRow += subtreeLines;
            } else if (ctx.currentRow > ctx.lastRow) {
                // Past visible region, skip
                ctx.currentRow += subtreeLines;
            } else {
                // Subtree overlaps visible region, recurse
                renderElement(child, indent + 1, ctx);
            }
        }

        // Close tag
        if (ctx.isVisible()) {
            renderCloseTag(element, indent, ctx.currentRow);
        }
        ctx.currentRow++;
    }

    private void renderTextNode(BaseElement element, int indent, RenderContext ctx) {
        List<StringBuffer> contentLines = element.getContentLines();
        if (contentLines.isEmpty()) {
            // Empty text node: still takes 1 line
            ctx.currentRow++;
            return;
        }
        for (StringBuffer line : contentLines) {
            if (ctx.isVisible()) {
                renderContentLine(element, line, indent, ctx.currentRow);
            }
            ctx.currentRow++;
        }
    }

    private void renderOpenTag(BaseElement element, int indent, int row) {
        int col = indent * INDENT_SIZE;

        // <tagName
        drawChar(col++, row, '<', tagColor, null);
        String tagName = element.getTagName();
        for (int i = 0; i < tagName.length(); i++) {
            drawChar(col++, row, tagName.charAt(i), tagColor, null);
        }

        // attributes
        for (Map.Entry<String, String> attr : element.getAttributes().entrySet()) {
            col = renderAttribute(col, row, attr.getKey(), attr.getValue());
        }

        // >
        drawChar(col, row, '>', tagColor, null);
    }

    private int renderAttribute(int col, int row, String name, String value) {
        // space
        drawChar(col++, row, ' ', textColor, null);

        // name
        for (int i = 0; i < name.length(); i++) {
            drawChar(col++, row, name.charAt(i), attrNameColor, null);
        }

        // =
        drawChar(col++, row, '=', textColor, null);

        // "value"
        drawChar(col++, row, '"', attrValueColor, null);
        for (int i = 0; i < value.length(); i++) {
            drawChar(col++, row, value.charAt(i), attrValueColor, null);
        }
        drawChar(col++, row, '"', attrValueColor, null);

        return col;
    }

    private void renderContentLine(BaseElement element, StringBuffer line, int indent, int row) {
        int col = indent * INDENT_SIZE;
        String elemId = element.getId();

        for (int i = 0; i < line.length(); i++) {
            boolean selected = isInSelection(elemId, i);
            Color fg = selected ? selectionFgColor : textColor;
            Color bg = selected ? selectionBgColor : null;
            drawChar(col++, row, line.charAt(i), fg, bg);
        }
    }

    private void renderCloseTag(BaseElement element, int indent, int row) {
        int col = indent * INDENT_SIZE;

        // </tagName>
        drawChar(col++, row, '<', tagColor, null);
        drawChar(col++, row, '/', tagColor, null);
        String tagName = element.getTagName();
        for (int i = 0; i < tagName.length(); i++) {
            drawChar(col++, row, tagName.charAt(i), tagColor, null);
        }
        drawChar(col, row, '>', tagColor, null);
    }

    /**
     * Context for rendering - tracks current row and visible range.
     */
    private static class RenderContext {
        int firstRow;
        int lastRow;
        int currentRow;

        RenderContext(int firstRow, int lastRow) {
            this.firstRow = firstRow;
            this.lastRow = lastRow;
            this.currentRow = 0;
        }

        boolean isVisible() {
            return currentRow >= firstRow && currentRow <= lastRow;
        }
    }
}
