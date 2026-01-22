package com.sodol.japp.subapps.poc.literator.dom_batch_tree.old;

import com.sodol.japp.ui.MonoSpaceFontTextRenderer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;

import java.util.List;
import java.util.Map;

public class DOMSourceView2 extends MonoSpaceFontTextRenderer {

    protected FormattedDOMTree tree;

    public DOMSourceView2(Composite parent, int style) {
        super(parent, style);
        setFontData(new FontData("Consolas", 10, SWT.NORMAL));
        setContentSize(80, 25);
        setBackgroundColor(getDisplay().getSystemColor(SWT.COLOR_WHITE));
        setGutterVisible(true);
        setGridVisible(true);
        setCaretBlinking(false);
        setCaretWidth(4);
        setCaretColor(255, 0, 0);
    }

    public void setTree(FormattedDOMTree tree) {
        this.tree = tree;
        if (tree != null) {
            tree.setOnUpdate(this::onTreeUpdate);
        }
        updateContentSize();
        redraw();
    }

    private void onTreeUpdate() {
        updateContentSize();
        redraw();
    }

    public FormattedDOMTree getTree() {
        return tree;
    }

    public void setCaretPosition(String elementId, int offset) {
        if (tree == null || elementId == null) {
            setCaretEnabled(false);
            return;
        }

        LineRange range = tree.getLineRange(elementId);
        if (range == null) {
            setCaretEnabled(false);
            return;
        }

        // Find first CONTENT line for this element
        List<Line> lines = tree.getLines();
        for (int row = range.getStartLine(); row <= range.getEndLine() && row < lines.size(); row++) {
            Line line = lines.get(row);
            if (line.getType() == LineType.CONTENT && line.getElementId().equals(elementId)) {
                int col = line.getIndentLevel() * tree.getIndentSize() + offset;
                setCaretEnabled(true);
                setCaretPosition(col, row);  // base class method
                ensureVisible(row, col);
                return;
            }
        }

        setCaretEnabled(false);
    }

    private void updateContentSize() {
        if (tree == null) {
            setContentSize(80, 25);
            return;
        }
        int rows = tree.getLineCount();
        int maxCols = computeMaxLineWidth();
        setContentSize(Math.max(80, maxCols + 10), Math.max(25, rows));
    }

    private int computeMaxLineWidth() {
        if (tree == null) return 80;

        int maxCols = 0;
        List<Line> lines = tree.getLines();
        for (Line line : lines) {
            int cols = line.getIndentLevel() * tree.getIndentSize();
            BaseElement element = tree.getElementById(line.getElementId());
            if (element == null) continue;

            switch (line.getType()) {
                case CONTENT:
                    cols += line.getEndOffset() - line.getStartOffset();
                    break;
                case OPEN_TAG:
                    cols += computeOpenTagWidth(element);
                    break;
                case CLOSE_TAG:
                    cols += computeCloseTagWidth(element);
                    break;
            }
            maxCols = Math.max(maxCols, cols);
        }
        return maxCols;
    }

    private int computeOpenTagWidth(BaseElement element) {
        int width = 1;  // <
        width += element.getTagName().length();

        String id = element.getId();
        if (id != null) {
            width += 1 + 2 + 1 + id.length() + 1;  // space + id= + quote + value + quote
        }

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

        Color fg = getDisplay().getSystemColor(SWT.COLOR_BLACK);
        List<Line> lines = tree.getLines();

        for (int row = getFirstVisibleRow(); row <= getLastVisibleRow() && row < lines.size(); row++) {
            Line line = lines.get(row);
            int col = line.getIndentLevel() * tree.getIndentSize();

            BaseElement element = tree.getElementById(line.getElementId());
            if (element == null) continue;

            switch (line.getType()) {
                case CONTENT:
                    drawChars(col, row, element.getTextContent(), line.getStartOffset(), line.getEndOffset(), fg, null);
                    break;
                case OPEN_TAG:
                    drawOpenTag(col, row, element, fg);
                    break;
                case CLOSE_TAG:
                    drawCloseTag(col, row, element, fg);
                    break;
            }
        }

        drawCaret();
    }

    private int drawOpenTag(int col, int row, BaseElement element, Color fg) {
        drawChar(col++, row, '<', fg, null);

        String tagName = element.getTagName();
        drawChars(col, row, tagName, 0, tagName.length(), fg, null);
        col += tagName.length();

        // id attribute
        String id = element.getId();
        if (id != null) {
            col = drawAttr(col, row, "id", id, fg);
        }

        // other attributes
        for (Map.Entry<String, String> attr : element.getAttributes().entrySet()) {
            col = drawAttr(col, row, attr.getKey(), attr.getValue(), fg);
        }

        drawChar(col++, row, '>', fg, null);
        return col;
    }

    private int drawAttr(int col, int row, String name, String value, Color fg) {
        drawChar(col++, row, ' ', fg, null);
        drawChars(col, row, name, 0, name.length(), fg, null);
        col += name.length();
        drawChar(col++, row, '=', fg, null);
        drawChar(col++, row, '"', fg, null);
        drawChars(col, row, value, 0, value.length(), fg, null);
        col += value.length();
        drawChar(col++, row, '"', fg, null);
        return col;
    }

    private int drawCloseTag(int col, int row, BaseElement element, Color fg) {
        drawChar(col++, row, '<', fg, null);
        drawChar(col++, row, '/', fg, null);

        String tagName = element.getTagName();
        drawChars(col, row, tagName, 0, tagName.length(), fg, null);
        col += tagName.length();

        drawChar(col++, row, '>', fg, null);
        return col;
    }
}
