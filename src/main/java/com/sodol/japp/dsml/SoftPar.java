package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.LogicalFontData;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.text.BreakIterator;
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

    //protected List<CharGridLine> lines = new ArrayList<>();

    protected List<PhysicalTextLine> lines = new ArrayList<>();

    protected List<TextRun> textRuns = new ArrayList<>();

    protected SubTextRun firstSubTextRun;
    protected SubTextRun lastSubTextRun;

    public SoftPar(StructuralBlock parent) {
        super(parent);
        add(new EOL(this));
    }

    @Override
    protected String getHtmlTag() {
        return "div";
    }

    void onChildTextRunAddedCharBox(TextRun textRun, int pos, char ch) {
        //getFirstLine().append(box);
    }

/*
    @Override
    protected CharGridLine getLastCharGridLine() {
        return lines.get(lines.size() - 1);
    }
*/


    @Override
    protected void calcMinWidth(RenderContext rc) {

        lines.clear();

        if (this.logicalFontData == null) {
            this.fontRef = parent.getFontRef();
        }

        minWidth = 0;

        firstSubTextRun = new SubTextRun(textRuns.get(0), null, 0);

        SubTextRun currentSubTextRun = firstSubTextRun;

        for (int i = 1; i < textRuns.size(); i++) {
            currentSubTextRun = currentSubTextRun.append(textRuns.get(i));
        }

        lastSubTextRun = currentSubTextRun;

        //firstSubTextRun.lineIsComplete();


        if (getWordWrapEnabled()) {

        } else {


            PhysicalTextLine line = new PhysicalTextLine();

            currentSubTextRun = firstSubTextRun;
            while (currentSubTextRun != null) {
                line.add(currentSubTextRun);
                currentSubTextRun = currentSubTextRun.next;
            }

            line.complete();

            lines.add(line);


            minWidth = lastSubTextRun.getXAfterLast();
        }


        //lines.clear();


/*
        CharGridLine firstLine = rc.charGrid.addLine();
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
*/
        if (showBorder) {
            minWidth += getBorderW();
        }
    }


    @Override
    public RenderContext doCalcDimensions(RenderContext rc) {

        //lines.clear();

        width = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek() - 1;

        if (width < minWidth) {
            width = minWidth;
        }

        for (PhysicalTextLine line : lines) {
            height += line.height;
        }

        if (showBorder) {
            height += getBorderH();
        }


/*
        CharGridLine firstLine = rc.charGrid.addLine();
        lines.add(firstLine);

        for (TextBlock child : children) {
            if (child instanceof TextRun textRun) {
                textRun.createCharBoxes(firstLine);
            } else {
                log.error("not tesxt run");
                //throw new RuntimeException()
            }
        }
*/

        //if (firstLine.isEmpty()) {
        //    firstLine.addBox(' ', fontRef);
        //}


/*
        if (getWordWrapEnabled()) {
            //wordWrapper.wrap(lines, availableWidth);
        } else {

            if (lines.size() > 1) {
                //removeWordWrap();
            }
        }

        // Calculate total height from all lines
        height = 0;
        for (CharGridLine line : lines) {
            // !!! boxes have width and x and stuff only after line.complete()
            line.complete();
            height += line.height;
        }

        if (showBorder) {
            height += getBorderH();
        }
*/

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

        for (PhysicalTextLine line : lines) {
            line.render(rc, startX);
        }
/*
        SubTextRun.CharBox box = firstSubTextRun.firstCharBox;
        while (box != null) {
            box.render(getDocument().getDrawingSurface(), startX + box.x, rc.y);
        }
*/

/*
        for (CharGridLine line : lines) {

            for (int i = 0; i < line.size(); i++) {
                CharGridBox box = line.get(i);
                box.render(getDocument().getDrawingSurface(), startX + box.getX(), rc.y);
            }

            rc.y += line.height;
        }
*/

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
                textRun.setLogicalFontData(fontData);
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
        if (child instanceof TextRun textRun) {
            if (textRuns.size() == 1 && textRuns.get(0) instanceof EOL) {
                textRuns.remove(0);
            }
            textRuns.add(textRun);
        } else {
            throw new RuntimeException("Cannot add child to SoftPar");
        }
        return child;
    }

    public class SubTextRun {
        TextRun textRun;
        int textRunOffset;
        int softParOffset;
        int length;
        int lastPositionInSoftPar;

        CharGridLine line;

        CharBox firstCharBox;
        CharBox lastCharBox;

        SubTextRun previous;
        SubTextRun next;

        public SubTextRun(TextRun textRun, SubTextRun previous, int softParOffset) {
            this.textRun = textRun;
            this.previous = previous;

            textRunOffset = 0;
            length = textRun.getLength();
            this.softParOffset = softParOffset;
            this.lastPositionInSoftPar = softParOffset + length - 1;

            createCharBoxes();
            if (previous != null) {
                previous.next = this;
            }
        }

        public SubTextRun(SubTextRun subTextRunToBeSplit, int softParOffset) {
        }

        public SubTextRun append(TextRun textRun) {
            SubTextRun subTextRun = new SubTextRun(textRun, this, softParOffset + length);
            return subTextRun;
        }

        public int getXAfterLast() {
            return lastCharBox.x + lastCharBox.width;
        }

/*
        public void split(int lastProcessedPosition) {
            // Calculate split point
            int splitPoint = lastProcessedPosition + 1;  // first char of remainder
            int charsBeforeSplit = splitPoint - softParOffset;
            int charsAfterSplit = length - charsBeforeSplit;

            // Create remainder SubTextRun
            SubTextRun remainder = new SubTextRun(this, splitPoint);
            remainder.textRunOffset = this.textRunOffset + charsBeforeSplit;
            remainder.length = charsAfterSplit;
            remainder.lastPositionInSoftPar = this.lastPositionInSoftPar;

            // Truncate this SubTextRun
            this.length = charsBeforeSplit;
            this.lastPositionInSoftPar = lastProcessedPosition;

            // Insert remainder into chain
            remainder.next = this.next;
            this.next = remainder;
        }
*/

        public void createCharBoxes() {
            CharBox previousCharBox = null;
            if (previous != null) {
                previousCharBox = previous.lastCharBox;
            }
            for (int i = 0; i < length; i++) {
                char ch = getTextRun().getStringBuilder().charAt(i);
                CharBox box = new CharBox(ch, fontRef);
                lastCharBox = box;
                if (previousCharBox != null) {
                    previousCharBox.setNext(box);
                }
                if (i == 0) {
                    firstCharBox = box;
                }
                previousCharBox = box;
            }
        }

        public TextRun getTextRun() {
            return textRun;
        }


        public class CharBox {

            final char ch;
            int x;           // X position within line
            // note it is mutable: depends on the next char due to kerning
            int width;

            int charIndex;

            CharBox next;

            int yOffset;

            final IFontRef fontRef;

            public CharBox(char ch, IFontRef fontRef) {
                this.ch = ch;
                this.fontRef = fontRef;
            }

            public void setNext(CharBox nextBox) {
                this.next = nextBox;
                calcWidthFromPair(nextBox.ch);
            }

            protected void calcWidthFromPair(char secondChar) {
                StringBuilder sb = new StringBuilder();
                sb.append(this.ch);
                sb.append(secondChar);
                String s = sb.toString();
                int[] widths = fontRef.getCharacterPositions(s);
                this.width = widths[0];
            }

            public void render(IDrawingSurface canvas, int x, int y) {
                // Baseline alignment: offset based on ascent difference
                //int drawY = y + (getLine().getAscent() - fontRef.getAscent());

                int drawY = y + yOffset;

                canvas.setFont(fontRef);
                canvas.setTextColor(GDI32.RGB(0, 0, 0));
                canvas.drawChar(x, drawY, ch);
            }

            public IFontRef getFontRef() {
                return fontRef;
            }
        }

    } // SubTextRun

    public class PhysicalTextLine extends ArrayList<SubTextRun> {

        boolean isComplete;

        protected int height;
        protected int ascent;

        public int getAscent() {
            return ascent;
        }

        public int getHeight() {
            return height;
        }

        public PhysicalTextLine() {
        }

        public void render(RenderContext rc, int startX) {

            SubTextRun.CharBox box = get(0).firstCharBox;
            IDrawingSurface surface = getDocument().getDrawingSurface();

            while (box != getLast().lastCharBox) {
                box.render(surface, startX + box.x, rc.y);
                box = box.next;
            }
            box.render(surface, startX + box.x, rc.y);

            rc.y += height;

        }

        public void processBoxOnComplete(SubTextRun.CharBox prevCharBox, SubTextRun.CharBox box) {
            if (box.getFontRef().getAscent() > ascent) {
                ascent = box.getFontRef().getAscent();
            }
            if (box.getFontRef().getHeight() > getHeight()) {
                height = box.getFontRef().getHeight();
            }

            if (prevCharBox != null) {
                box.x = prevCharBox.x + prevCharBox.width;
            }
        }

        public void complete() {

            if (isComplete) {
                log.warn("Already complete");
                return;
            }

            SubTextRun.CharBox box = get(0).firstCharBox;

            SubTextRun.CharBox prevCharBox = null;

            while (box != getLast().lastCharBox) {
                processBoxOnComplete(prevCharBox, box);

                prevCharBox = box;

                box = box.next;
            }

            processBoxOnComplete(prevCharBox, box);
            box.calcWidthFromPair(',');


            // offset y

/*
            box = get(0).firstCharBox;
            prevCharBox = null;

            while (box != getLast().lastCharBox) {
                box.yOffset = ascent - box.fontRef.getAscent();
                prevCharBox = box;
                box = box.next;
            }

            processBoxOnComplete(prevCharBox, box);
            box.calcWidthFromPair(',');
*/


            isComplete = true;

/*
                public void lineIsComplete() {
                    CharBox currentCharBox = this.firstCharBox.next;
                    CharBox prevCharBox = this.firstCharBox;
                    while (currentCharBox != null) {
                        currentCharBox.x = prevCharBox.x + prevCharBox.width;
                        prevCharBox = currentCharBox;
                        currentCharBox = currentCharBox.next;
                    }
                    prevCharBox.calcWidthFromPair(',');
                }
*/


        }

    }



/*
    public class WordWrapper {

        SubTextRun firstSubTextRun;

        String text;

        int minWidth;

        // if availableWidth is negative, we are just looking for minWidth
        public void calc(int availableWidth) {

            int softParOffset = 0;
            SubTextRun lastSubTextRun = null;

            StringBuilder sb = new StringBuilder();

            CharGridLine singleLine = new CharGridLine();

            for (TextBlock child : children) {
                if (child instanceof TextRun textRun) {
                    SubTextRun subTextRun = new SubTextRun(textRun, softParOffset);
                    subTextRun.createCharBoxes(singleLine);
                    sb.append(textRun.getStringBuilder());
                    if (firstSubTextRun == null) {
                        firstSubTextRun = subTextRun;
                    }
                    softParOffset += textRun.getLength();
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
            int lastBreak = 0;
            SubTextRun currentSubTextRun = firstSubTextRun;
            int positionBeingProcessed = -1;

            CharGridLine currentLine = emptyFirstLine;

            while (pos != BreakIterator.DONE) {

                if (pos == 0) {
                    pos = breakIterator.next();
                    continue;
                }

                int segmentLength = pos - lastBreak;

                for (int i = 0; i < segmentLength; i++) {
                    positionBeingProcessed++;
                    if (positionBeingProcessed <= currentSubTextRun.lastPositionInSoftPar) {

                    } else {
                        currentSubTextRun.createCharBoxes(currentLine);
                        currentSubTextRun = currentSubTextRun.next;
                    }
                }

                if (currentLine)
                    currentSubTextRun.split(positionBeingProcessed);
                currentSubTextRun.createCharBoxes(currentLine);
                currentLine = currentLine.getGrid().addLine();

                lastBreak = pos;
                pos = breakIterator.next();
            }

        }
    }
*/

}
