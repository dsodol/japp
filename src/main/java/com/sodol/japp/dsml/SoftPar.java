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

    CharGrid.CharGridLine firstLine;

    public SoftPar(StructuralBlock parent) {
        super(parent);
        CharGrid.CharGridLine previousLine = getParent().getPreviousCharGridLine(this);
        if (previousLine == null) {
            firstLine = getCharGrid().add();
        }
        else {
            firstLine = previousLine.addSuccessor();
        }
        new EOL(this);
    }

    @Override
    protected String getHtmlTag() {
        return "div";
    }

    void onChildTextRunAddedCharBox(TextRun textRun, int pos, CharGrid.CharGridBox box) {
        firstLine.append(box);
    }

    @Override
    protected CharGrid.CharGridLine getLastCharGridLine() {
        return firstLine;
    }

    @Override
    protected void calcMinDimensions() {
        super.calcMinDimensions();
    }

    @Override
    public RenderContext calcDimensions(RenderContext rc) {
        int w = 0;
        CharGrid.CharGridBox box = firstLine.firstBox;
        while (box!=null) {
            w += box.getWidth();
            this.height = box.getHeight();
            box = box.getNext();
        }
        this.width = w;
        return rc;
    }

    @Override
    void render(RenderContext rc) {

        if (showBorder) {
            drawBlockBorder(rc);
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
            rc.currentLeftIndent += getDocument().getBorderLineThickness()+ getDocument().getLeftBorderMargin();
        }

        CharGrid.CharGridBox box = firstLine.firstBox;
        while (box != null) {
            box.render(getDsCanvas(), rc.currentLeftIndent + box.getX(), rc.y);
            box = box.getNext();
        }
        rc.y += firstLine.height;

        if (showBorder) {
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBottomBorderMargin();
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
                default -> fontData;
            };
            for (Node child : el.childNodes()) {
                parseNode(child, newFontData);
            }
        }
    }
}
