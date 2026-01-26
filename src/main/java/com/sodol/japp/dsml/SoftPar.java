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

    Contains at least one physical line.
    The semantic line always ends with EOL (special TextRun).

 */

public class SoftPar extends StructuralBlock {

    protected List<CharGrid.CharGridLine> lines = new ArrayList<>();
    protected boolean wordWrapEnabled = true;
    protected final WordWrapper wordWrapper = new WordWrapper();

    protected final EOL eol;

    public SoftPar(StructuralBlock parent) {
        super(parent);
        CharGrid.CharGridLine previousLine = getParent().getPreviousCharGridLine(this);
        CharGrid.CharGridLine firstLine;
        if (previousLine == null) {
            firstLine = getCharGrid().add();
        }
        else {
            firstLine = getCharGrid().insertAfter(previousLine);
        }
        lines.add(firstLine);
        eol = new EOL(this);
    }

    protected CharGrid.CharGridLine getFirstLine() {
        return lines.get(0);
    }

    @Override
    protected String getHtmlTag() {
        return "div";
    }

    void onChildTextRunAddedCharBox(TextRun textRun, int pos, CharGrid.CharGridLine.CharGridBox box) {
        getFirstLine().append(box);
    }

    @Override
    protected CharGrid.CharGridLine getLastCharGridLine() {
        return lines.get(lines.size() - 1);
    }

    @Override
    protected void calcMinDimensions() {
        // Soft Par is a special case - it calculates its dimensions in a special way
        //super.calcMinDimensions();
    }

    @Override
    public RenderContext calcDimensions(RenderContext rc) {

        // Soft Par is a special case - it calculates its dimensions in a special way
        //super.calcDimensions(rc);

        minWidth = 0;
        minHeight = 0;

        if (showBorder) {
            minHeight += getBorderH();
            minWidth += getBorderW();
        }

        //////////////////

        int availableWidth = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek();

        if (wordWrapEnabled) {
            wordWrapper.wrap(lines, availableWidth);
        }
        else if (lines.size()>1) {
            removeWordWrap();
        }

        // Calculate total height from all lines
        int totalHeight = 0;
        for (CharGrid.CharGridLine line : lines) {
            totalHeight += line.height;
        }
        this.height += totalHeight;

        return rc;
    }

    protected void removeWordWrap() {
        CharGrid.CharGridLine.CharGridBox eolBox = lines.get(0).lastBox;
        for (int i=1; i<lines.size(); i++) {
            CharGrid.CharGridLine line = lines.get(i);
            CharGrid.CharGridLine.CharGridBox box = line.firstBox;
            eolBox.addSuccessor(box);
            eolBox = line.lastBox;
            getCharGrid().remove(line);
            lines.remove(1);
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
            CharGrid.CharGridLine.CharGridBox box = line.firstBox;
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

    @Override
    protected void calcMinWidth() {
        //super.calcMinWidth();
    }

    @Override
    protected TextBlock add(TextBlock child) {
        //super.add(child);

        if (child instanceof EOL) {
            children.add(child);
        }
        else {
            children.add(children.size() - 1, child);
        }

        return child;
    }
}
