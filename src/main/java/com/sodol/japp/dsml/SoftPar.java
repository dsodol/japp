package com.sodol.japp.dsml;

import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.LogicalFontData;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.text.BreakIterator;
import java.text.spi.BreakIteratorProvider;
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
    protected void calcMinWidth(RenderContext rc) {
        lines.clear();

        minWidth = 0;

        CharGrid.Line firstLine = rc.charGrid.addLine();
        lines.add(firstLine);

        for (TextBlock child : children) {
            if (child instanceof TextRun textRun) {
                textRun.createCharBoxes(firstLine);
            } else {
                log.error("not text run");
                //throw new RuntimeException()
            }
        }

        if (getWordWrapEnabled()) {

        } else {
            minWidth = firstLine.getWidth();
        }

        if (showBorder) {
            minWidth += getBorderW();
        }
    }


    @Override
    public RenderContext doCalcDimensions(RenderContext rc) {

        lines.clear();

        width = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek() - 1;

        if (width < minWidth) {
            width = minWidth;
        }

        CharGrid.Line firstLine = rc.charGrid.addLine();
        lines.add(firstLine);

        for (TextBlock child : children) {
            if (child instanceof TextRun textRun) {
                textRun.createCharBoxes(firstLine);
            } else {
                log.error("not tesxt run");
                //throw new RuntimeException()
            }
        }

        //if (firstLine.isEmpty()) {
        //    firstLine.addBox(' ', fontRef);
        //}


        if (getWordWrapEnabled()) {
            //wordWrapper.wrap(lines, availableWidth);
        } else {

            if (lines.size() > 1) {
                //removeWordWrap();
            }
        }

        // Calculate total height from all lines
        height = 0;
        for (CharGrid.Line line : lines) {
            // !!! boxes have width and x and stuff only after line.complete()
            line.complete();
            height += line.height;
        }

        if (showBorder) {
            height += getBorderH();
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
            //rc.pushLeft(getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin());
            //rc.pushRight(getDocument().getBorderLineThickness() + getDocument().getRightBorderMargin());
        }

        int startX = rc.x + rc.leftIndent.peek();
        if (showBorder) {
            startX += getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin();
        }


        for (CharGrid.Line line : lines) {

            for (int i = 0; i < line.size(); i++) {
                CharGrid.Line.Box box = line.get(i);
                box.render(getDocument().getDrawingSurface(), startX + box.getX(), rc.y);
            }

            rc.y += line.height;
        }

        if (showBorder) {
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBottomBorderMargin();
            //rc.leftIndent.pop();
            //rc.rightIndent.pop();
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
    protected TextBlock add(TextBlock child) {
        return super.add(child);
    }

    public class SubTextRun {
        TextRun textRun;
        int textRunOffset;
        int softParOffset;
        int length;

        CharGrid.Line line;

        List<CharGrid.Line.Box> charBoxes = new ArrayList<>();

        //SubTextRun previous;
        SubTextRun next;

        public SubTextRun(TextRun textRun, int softParOffset) {
            this.textRun = textRun;
            textRunOffset = 0;
            length = textRun.getLength();
            this.softParOffset = softParOffset;
        }
    }

    public class WordWrapper {

        SubTextRun firstSubTextRun;

        String text;

        int minWidth;

        // if availableWidth is negative, we are just looking for minWidth
        public void calc(int availableWidth) {

            int i = 0;
            SubTextRun lastSubTextRun = null;

            StringBuilder sb = new StringBuilder();

            for (TextBlock child : children) {
                if (child instanceof TextRun textRun) {
                    SubTextRun subTextRun = new SubTextRun(textRun, i);
                    sb.append(textRun.getStringBuilder());
                    if (firstSubTextRun == null) {
                        firstSubTextRun = subTextRun;
                    }
                    i += textRun.getLength();
                    if (lastSubTextRun != null) {
                        lastSubTextRun.next = subTextRun;
                    }
                    lastSubTextRun = subTextRun;
                }
            }

            this.text = sb.toString();

            BreakIterator breakIterator = BreakIterator.getLineInstance();
            breakIterator.setText(text);

            int pos = breakIterator.first();
            while (pos != BreakIterator.DONE) {
                //breakPositions.add(pos);
                pos = breakIterator.next();
            }

        }
    }
}
