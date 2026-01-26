package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.util.ArrayList;
import java.util.List;

/*

    "Soft paragraph".

    Which is a single "semantic" text line, without line breaks set by the author.
    Can be split into several lines when word wrapping is on.

 */

public class SoftPar extends StructuralBlock {

    protected List<CharGrid.CharGridLine> lines = new ArrayList<>();
    protected boolean wordWrapEnabled = true;

    public SoftPar(StructuralBlock parent) {
        super(parent);
        CharGrid.CharGridLine previousLine = getParent().getPreviousCharGridLine(this);
        CharGrid.CharGridLine firstLine;
        if (previousLine == null) {
            firstLine = getCharGrid().add();
        }
        else {
            firstLine = previousLine.addSuccessor();
        }
        lines.add(firstLine);
        new EOL(this);
    }

    protected CharGrid.CharGridLine getFirstLine() {
        return lines.get(0);
    }

    @Override
    protected String getHtmlTag() {
        return "div";
    }

    void onChildTextRunAddedCharBox(TextRun textRun, int pos, CharGrid.CharGridBox box) {
        getFirstLine().append(box);
    }

    @Override
    protected CharGrid.CharGridLine getLastCharGridLine() {
        return lines.get(lines.size() - 1);
    }

    @Override
    protected void calcMinDimensions() {
        super.calcMinDimensions();

        if (wordWrapEnabled) {
            // minWidth = longest word
            int maxWordWidth = 0;
            int currentWordWidth = 0;

            CharGrid.CharGridBox box = getFirstLine().firstBox;
            while (box != null) {
                if (box.ch == ' ') {
                    if (currentWordWidth > maxWordWidth) {
                        maxWordWidth = currentWordWidth;
                    }
                    currentWordWidth = 0;
                } else {
                    currentWordWidth += box.getWidth();
                }
                box = box.getNext();
            }
            // Don't forget last word
            if (currentWordWidth > maxWordWidth) {
                maxWordWidth = currentWordWidth;
            }
            this.minWidth = maxWordWidth;
        } else {
            // No wrap: entire content is unbreakable
            int totalWidth = 0;
            CharGrid.CharGridBox box = getFirstLine().firstBox;
            while (box != null) {
                totalWidth += box.getWidth();
                box = box.getNext();
            }
            this.minWidth = totalWidth;
        }
    }

    @Override
    public RenderContext calcDimensions(RenderContext rc) {

        super.calcDimensions(rc);

        // Consolidate all boxes back to first line before re-wrapping
        consolidateToFirstLine();

        int availableWidth = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek();

        if (wordWrapEnabled) {
            performWordWrap(availableWidth);
        }

        // Calculate total height from all lines
        int totalHeight = 0;
        for (CharGrid.CharGridLine line : lines) {
            totalHeight += line.height;
        }
        this.height += totalHeight;

        return rc;
    }

    protected void consolidateToFirstLine() {
        if (lines.size() <= 1) {
            return;
        }

        CharGrid.CharGridLine firstLine = getFirstLine();

        // Move boxes from subsequent lines to first line
        for (int i = 1; i < lines.size(); i++) {
            CharGrid.CharGridLine line = lines.get(i);
            if (line.firstBox != null) {
                // Reconnect: firstLine's last connects to line's first
                if (firstLine.lastBox != null) {
                    firstLine.lastBox.next = line.firstBox;
                    line.firstBox.previous = firstLine.lastBox;
                    firstLine.lastBox = line.lastBox;
                } else {
                    firstLine.firstBox = line.firstBox;
                    firstLine.lastBox = line.lastBox;
                }
            }
        }

        // Remove extra lines (keep only first)
        while (lines.size() > 1) {
            lines.remove(lines.size() - 1);
        }

        // Recalculate positions and height
        if (firstLine.firstBox != null) {
            firstLine.firstBox.recalcPosition();
        }
        firstLine.calcHeight();
    }

    protected void performWordWrap(int availableWidth) {
        CharGrid.CharGridLine currentLine = getFirstLine();
        CharGrid.CharGridBox box = currentLine.firstBox;

        if (box == null) {
            return;
        }

        int lineWidth = 0;
        CharGrid.CharGridBox wordStart = box;
        int wordWidth = 0;

        while (box != null) {
            if (box.ch == ' ') {
                // End of word - include the space in current word
                wordWidth += box.getWidth();

                // Check if word fits on current line
                if (lineWidth + wordWidth > availableWidth && lineWidth > 0) {
                    // Wrap: start new line at wordStart
                    currentLine.detachFrom(wordStart);
                    CharGrid.CharGridLine newLine = currentLine.addSuccessor();
                    lines.add(newLine);
                    newLine.append(wordStart);
                    currentLine = newLine;
                    lineWidth = wordWidth;
                } else {
                    lineWidth += wordWidth;
                }

                // Start next word
                wordStart = box.next;
                wordWidth = 0;
            } else {
                wordWidth += box.getWidth();
            }

            box = box.next;
        }

        // Handle last word (no trailing space)
        if (wordWidth > 0 && wordStart != null) {
            if (lineWidth + wordWidth > availableWidth && lineWidth > 0) {
                currentLine.detachFrom(wordStart);
                CharGrid.CharGridLine newLine = currentLine.addSuccessor();
                lines.add(newLine);
                newLine.append(wordStart);
            }
        }
    }

    @Override
    void render(RenderContext rc) {

        if (showBorder) {
            drawBlockBorder(rc);
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
            rc.pushLeft(getDocument().getBorderLineThickness()+ getDocument().getLeftBorderMargin());
            rc.pushRight(getDocument().getBorderLineThickness() + getDocument().getRightBorderMargin());
        }

        for (CharGrid.CharGridLine line : lines) {
            CharGrid.CharGridBox box = line.firstBox;
            while (box != null) {
                box.render(getDsCanvas(), rc.leftIndent.peek() + box.getX(), rc.y);
                box = box.getNext();
            }
            rc.y += line.height;
        }

        if (showBorder) {
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBottomBorderMargin();
            rc.leftIndent.pop();
            rc.rightIndent.pop();
        }
    }

    public void parseNode(Node node, FontData fontData) {
        if (node instanceof TextNode tn) {
            String text = tn.text();  // Already normalized by HtmlWhitespaceNormalizer
            if (!text.isEmpty()) {
                TextRun textRun = new TextRun(this);
                textRun.setFontRef(getDsCanvas().registerFont(fontData));
                textRun.append(text);
            }
        } else if (node instanceof Element el) {
            FontData newFontData = switch (el.tagName()) {
                case "em", "i" -> new FontData(fontData.getName(), fontData.getHeight(),
                                               fontData.getStyle() | SWT.ITALIC);
                case "strong", "b" -> new FontData(fontData.getName(), fontData.getHeight(),
                                                   fontData.getStyle() | SWT.BOLD);
                case "code" -> new FontData("Consolas", fontData.getHeight(), fontData.getStyle());
                case "span" -> fontData;  // span → TextRun with inherited font
                default -> fontData;      // unknown inline → extract text with inherited font
            };
            for (Node child : el.childNodes()) {
                parseNode(child, newFontData);
            }
        }
    }
}
