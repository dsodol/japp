package com.sodol.japp.dsml;

import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.LogicalFontData;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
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
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected List<CharGrid.Line> lines = new ArrayList<>();

    public SoftPar(StructuralBlock parent) {
        super(parent);
    }

    @Override
    protected String getHtmlTag() {
        return "div";
    }

    void onChildTextRunAddedCharBox(TextRun textRun, int pos, char ch) {
        //getFirstLine().append(box);
    }

    @Override
    protected CharGrid.Line getLastCharGridLine() {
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

        lines.clear();

        minWidth = 0;
        minHeight = 0;

        if (showBorder) {
            minHeight += getBorderH();
            minWidth += getBorderW();
        }

        int w = rc.width - rc.leftIndent.peek() -rc.rightIndent.peek() -1;

        if (w < minWidth) {
            w = minWidth;
        }

        this.width = w;


        //////////////////

        int availableWidth = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek();

        CharGrid.Line firstLine = rc.charGrid.addLine();
        lines.add(firstLine);

        for (TextBlock child:children) {
            if (child instanceof TextRun textRun) {
                textRun.createCharBoxes(firstLine);
            }
            else {
                log.error("not tesxt run");
                //throw new RuntimeException()
            }
        }

        //if (firstLine.isEmpty()) {
        //    firstLine.addBox(' ', fontRef);
        //}



        if (getWordWrapEnabled()) {
            //wordWrapper.wrap(lines, availableWidth);
        }
        else {

            if (lines.size()>1) {
                //removeWordWrap();
            }
        }

        // Calculate total height from all lines
        int totalHeight = 0;
        for (CharGrid.Line line : lines) {
            line.complete();
            totalHeight += line.height;
        }
        this.height += totalHeight;

        if (!getWordWrapEnabled()) {
            minWidth += lines.get(0).getWidth();
            if (width<minWidth) {
                width = minWidth;
            }
        }

        return rc;
    }

    protected void removeWordWrap() {
/*
        CharGrid.Line.Box eolBox = lines.get(0).lastBox;
        for (int i=1; i<lines.size(); i++) {
            CharGrid.Line line = lines.get(i);
            CharGrid.Line.Box box = line.firstBox;
            eolBox.addSuccessor(box);
            eolBox = line.lastBox;
            getCharGrid().remove(line);
            lines.remove(1);
        }
*/
    }

    @Override
    void render(RenderContext rc) {

        if (showBorder) {
            drawBlockBorder(rc);
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
            rc.pushLeft(getDocument().getBorderLineThickness()+ getDocument().getLeftBorderMargin());
            rc.pushRight(getDocument().getBorderLineThickness() + getDocument().getRightBorderMargin());
        }

        for (CharGrid.Line line : lines) {

            for (int i=0; i<line.size(); i++) {
                CharGrid.Line.Box box = line.get(i);
                box.render(getDocument().getDrawingSurface(), rc.leftIndent.peek() + box.getX(), rc.y);
            }

            rc.y += line.height;
        }


        if (showBorder) {
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBottomBorderMargin();
            rc.leftIndent.pop();
            rc.rightIndent.pop();
        }
    }

    public void parseNode(Node node, LogicalFontData fontData) {
        if (node instanceof TextNode tn) {
            String text = tn.text();  // Already normalized by HtmlWhitespaceNormalizer
            if (!text.isEmpty()) {
                TextRun textRun = new TextRun(this);
                textRun.setFontRef(fontData);
                textRun.append(text);
            }
        } else if (node instanceof Element el) {
            LogicalFontData newFontData = switch (el.tagName()) {
                case "em", "i" -> new LogicalFontData(fontData).setItalic(true);
                case "strong", "b" -> new LogicalFontData(fontData).setBold(true);
                case "code" -> new LogicalFontData(fontData).setName("Consolas");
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
        return super.add(child);
    }
}
