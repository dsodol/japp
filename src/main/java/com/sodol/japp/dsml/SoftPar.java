package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.LogicalFontData;
import com.vladsch.flexmark.ast.*;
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

        if (getWordWrapEnabled()) {
            WordWrapper wrapper = new WordWrapper();
            wrapper.calc(buildSingleLine(), -1);
            minWidth = wrapper.minWidth;
        } else {
            PhysicalTextLine line = buildSingleLine();
            lines.add(line);
            minWidth = lastSubTextRun.getXAfterLast();
        }


        if (showBorder) {
            minWidth += getBorderW();
        }
    }

    private PhysicalTextLine buildSingleLine() {
        PhysicalTextLine line = new PhysicalTextLine();
        SubTextRun subTextRun = firstSubTextRun;
        while (subTextRun != null) {
            line.add(subTextRun);
            subTextRun = subTextRun.next;
        }
        line.complete();
        return line;
    }

    @Override
    public RenderContext doCalcDimensions(RenderContext rc) {
        width = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek() - 1;

        if (width < minWidth) {
            width = minWidth;
        }

        if (getWordWrapEnabled()) {
            lines.clear();
            int availableWidth = width;
            if (showBorder) {
                availableWidth -= getBorderW();
            }
            WordWrapper wrapper = new WordWrapper();
            lines = wrapper.calc(buildSingleLine(), availableWidth);
        }
        // else: lines already populated in calcMinWidth

        height = 0;
        for (PhysicalTextLine line : lines) {
            height += line.height;
        }

        if (showBorder) {
            height += getBorderH();
        }

        if (rc.mouseY >= 0) {
            hitTestMouse(rc);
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

    private void hitTestMouse(RenderContext rc) {
        int lineY = rc.y;
        if (showBorder) {
            lineY += getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
        }

        // Find hit line
        PhysicalTextLine hitLine = null;
        for (PhysicalTextLine line : lines) {
            if (rc.mouseY >= lineY && rc.mouseY < lineY + line.height) {
                hitLine = line;
                break;
            }
            lineY += line.height;
        }
        if (hitLine == null) return;

        rc.mouseHitLine = hitLine;

        // Compute startX (same logic as render)
        int startX = rc.leftIndent.isEmpty() ? 0 : rc.leftIndent.peek();
        if (showBorder) {
            startX += getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin();
        }

        int localMouseX = rc.mouseX - startX;

        // Find hit CharBox
        SubTextRun.CharBox box = hitLine.get(0).firstCharBox;
        SubTextRun.CharBox lastBox = hitLine.getLast().lastCharBox;
        while (box != null) {
            if (localMouseX >= box.x && localMouseX < box.x + box.width) {
                rc.mouseHitCharBox = box;
                break;
            }
            if (box == lastBox) break;
            box = box.next;
        }

        // Find hit SubTextRun
        if (rc.mouseHitCharBox != null) {
            for (SubTextRun subTextRun : hitLine) {
                if (rc.mouseHitCharBox.x >= subTextRun.firstCharBox.x
                        && rc.mouseHitCharBox.x <= subTextRun.lastCharBox.x) {
                    rc.mouseHitSubTextRun = subTextRun;
                    break;
                }
            }
        }
    }

    @Override
    void render(RenderContext rc) {


        if (showBorder) {
            drawBlockBorder(rc);
            rc.y += getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
            //rc.pushLeft(getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin());
            //rc.pushRight(getDocument().getBorderLineThickness() + getDocument().getRightBorderMargin());
        }

        int startX = rc.x;
        if (!rc.leftIndent.isEmpty()) {
            startX += rc.leftIndent.peek();
        }

        if (showBorder) {
            startX += getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin();
        }

        for (PhysicalTextLine line : lines) {
            line.render(rc, startX);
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

    public void parseMarkdownNode(com.vladsch.flexmark.util.ast.Node node, LogicalFontData fontData) {
        if (node instanceof Text text) {
            String chars = text.getChars().toString();
            if (!chars.isEmpty()) {
                TextRun textRun = new TextRun(this);
                textRun.append(chars);
                textRun.setLogicalFontData(fontData);
            }
        } else if (node instanceof Code code) {
            String literal = code.getText().toString();
            if (!literal.isEmpty()) {
                TextRun textRun = new TextRun(this);
                textRun.setLogicalFontData(new LogicalFontData(fontData).setName("Consolas"));
                textRun.append(literal);
            }
        } else if (node instanceof Emphasis) {
            LogicalFontData italicFont = new LogicalFontData(fontData).setItalic(true);
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, italicFont);
            }
        } else if (node instanceof StrongEmphasis) {
            LogicalFontData boldFont = new LogicalFontData(fontData).setBold(true);
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, boldFont);
            }
        } else if (node instanceof com.vladsch.flexmark.ext.gfm.strikethrough.Strikethrough) {
            LogicalFontData strikeFont = new LogicalFontData(fontData).setStrikethrough(true);
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, strikeFont);
            }
        } else if (node instanceof Link) {
            LogicalFontData linkFont = new LogicalFontData(fontData)
                    .setColor(GDI32.RGB(0, 0, 238))
                    .setUnderline(true);
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, linkFont);
            }
        } else if (node instanceof com.vladsch.flexmark.ext.footnotes.Footnote fn) {
            com.vladsch.flexmark.ext.footnotes.FootnoteBlock fb = fn.getFootnoteBlock();
            String label = String.valueOf(fb != null ? fb.getFootnoteOrdinal() + 1 : 0);
            LogicalFontData superFont = new LogicalFontData(fontData)
                    .setSize((int) (fontData.getSize() * 0.7))
                    .setColor(GDI32.RGB(0, 0, 238));
            TextRun textRun = new TextRun(this);
            textRun.setLogicalFontData(superFont);
            textRun.append(label);
        } else if (node instanceof AutoLink al) {
            LogicalFontData linkFont = new LogicalFontData(fontData)
                    .setColor(GDI32.RGB(0, 0, 238))
                    .setUnderline(true);
            TextRun textRun = new TextRun(this);
            textRun.setLogicalFontData(linkFont);
            textRun.append(al.getText().unescape());
        } else if (node instanceof MailLink ml) {
            LogicalFontData linkFont = new LogicalFontData(fontData)
                    .setColor(GDI32.RGB(0, 0, 238))
                    .setUnderline(true);
            TextRun textRun = new TextRun(this);
            textRun.setLogicalFontData(linkFont);
            textRun.append(ml.getText().unescape());
        } else if (node instanceof LinkRef) {
            LogicalFontData linkFont = new LogicalFontData(fontData)
                    .setColor(GDI32.RGB(0, 0, 238))
                    .setUnderline(true);
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, linkFont);
            }
        } else if (node instanceof Image img) {
            LogicalFontData imgFont = new LogicalFontData(fontData)
                    .setColor(GDI32.RGB(128, 128, 128))
                    .setItalic(true);
            String alt = img.getText().toString();
            TextRun textRun = new TextRun(this);
            textRun.setLogicalFontData(imgFont);
            textRun.append("[Image: " + alt + "]");
        } else if (node instanceof ImageRef ir) {
            LogicalFontData imgFont = new LogicalFontData(fontData)
                    .setColor(GDI32.RGB(128, 128, 128))
                    .setItalic(true);
            String alt = ir.getText().toString();
            TextRun textRun = new TextRun(this);
            textRun.setLogicalFontData(imgFont);
            textRun.append("[Image: " + alt + "]");
        } else if (node instanceof com.vladsch.flexmark.ext.gfm.strikethrough.Subscript) {
            LogicalFontData subFont = new LogicalFontData(fontData)
                    .setSize((int) (fontData.getSize() * 0.7));
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, subFont);
            }
        } else if (node instanceof com.vladsch.flexmark.ext.superscript.Superscript) {
            LogicalFontData supFont = new LogicalFontData(fontData)
                    .setSize((int) (fontData.getSize() * 0.7));
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, supFont);
            }
        } else if (node instanceof com.sodol.japp.dsml.flexmark.Highlight) {
            LogicalFontData highlightFont = new LogicalFontData(fontData)
                    .setColor(GDI32.RGB(128, 0, 128));
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, highlightFont);
            }
        } else if (node instanceof TextBase) {
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, fontData);
            }
        } else if (node instanceof com.vladsch.flexmark.ext.attributes.AttributesNode) {
            // Metadata node ({#id .class}) — produces no visible output
        } else if (node instanceof SoftLineBreak) {
            TextRun textRun = new TextRun(this);
            textRun.setLogicalFontData(fontData);
            textRun.append(" ");
        } else {
            String text = extractPlainText(node);
            if (!text.isEmpty()) {
                TextRun textRun = new TextRun(this);
                textRun.setLogicalFontData(fontData);
                textRun.append(text);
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

        private SubTextRun() {
            // For split() use only
        }

        public SubTextRun append(TextRun textRun) {
            SubTextRun subTextRun = new SubTextRun(textRun, this, softParOffset + length);
            return subTextRun;
        }

        public int getXAfterLast() {
            return lastCharBox.x + lastCharBox.width;
        }

        public SubTextRun split(int splitSoftParPos) {
            int localSplit = splitSoftParPos - softParOffset;

            // Find the last CharBox of the truncated SubTextRun (position localSplit - 1)
            CharBox newLastCharBox = this.firstCharBox;
            for (int i = 1; i < localSplit; i++) {
                newLastCharBox = newLastCharBox.next;
            }
            CharBox remainderFirstCharBox = newLastCharBox.next;

            // Create remainder SubTextRun
            SubTextRun remainder = new SubTextRun();
            remainder.textRun = this.textRun;
            remainder.textRunOffset = this.textRunOffset + localSplit;
            remainder.softParOffset = splitSoftParPos;
            remainder.length = this.length - localSplit;
            remainder.lastPositionInSoftPar = this.lastPositionInSoftPar;
            remainder.firstCharBox = remainderFirstCharBox;
            remainder.lastCharBox = this.lastCharBox;

            // Truncate this SubTextRun
            this.length = localSplit;
            this.lastPositionInSoftPar = splitSoftParPos - 1;
            this.lastCharBox = newLastCharBox;

            // Insert remainder into SubTextRun chain
            remainder.previous = this;
            remainder.next = this.next;
            if (this.next != null) {
                this.next.previous = remainder;
            }
            this.next = remainder;

            // Update SoftPar's lastSubTextRun if this was the last
            if (SoftPar.this.lastSubTextRun == this) {
                SoftPar.this.lastSubTextRun = remainder;
            }

            return remainder;
        }

        public void createCharBoxes() {
            CharBox previousCharBox = null;
            if (previous != null) {
                previousCharBox = previous.lastCharBox;
            }
            for (int i = 0; i < length; i++) {
                char ch = getTextRun().getStringBuilder().charAt(i);
                CharBox box = new CharBox(ch, textRun.getFontRef());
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
                this.width = fontRef.getCharPairWidth(this.ch, secondChar);
            }

            public void render(IDrawingSurface canvas, int x, int y) {
                // Baseline alignment: offset based on ascent difference
                //int drawY = y + (getLine().getAscent() - fontRef.getAscent());

                int drawY = y + yOffset;

                //canvas.setFont(fontRef);
                //canvas.setTextColor(GDI32.RGB(0, 0, 0));
                canvas.drawChar(x, drawY, ch, fontRef.getColor(), fontRef);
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
            boolean highlight = getDocument().highlightMousePosition;

            while (box != getLast().lastCharBox) {
                if (highlight && box == rc.mouseHitCharBox) {
                    surface.fillRect(startX + box.x, rc.y, box.width, height, GDI32.RGB(173, 216, 230));
                }
                box.render(surface, startX + box.x, rc.y);
                box = box.next;
            }
            if (highlight && box == rc.mouseHitCharBox) {
                surface.fillRect(startX + box.x, rc.y, box.width, height, GDI32.RGB(173, 216, 230));
            }
            box.render(surface, startX + box.x, rc.y);

            rc.y += height;

        }

        public void processBoxOnComplete(SubTextRun.CharBox prevCharBox, SubTextRun.CharBox box) {
            if (box.getFontRef().getAscent() > ascent) {
                ascent = box.getFontRef().getAscent();
            }
            if (box.getFontRef().getCellHeight() > getHeight()) {
                height = box.getFontRef().getCellHeight();
            }

            if (prevCharBox != null) {
                box.x = prevCharBox.x + prevCharBox.width;
            } else {
                box.x = 0;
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


            // Second pass: set yOffset for baseline alignment
            box = get(0).firstCharBox;
            while (box != getLast().lastCharBox) {
                box.yOffset = ascent - box.fontRef.getAscent();
                box = box.next;
            }
            box.yOffset = ascent - box.fontRef.getAscent();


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


    public class WordWrapper {

        String text;

        int minWidth;

        List<UnbreakableSegment> unbreakableSegments = new ArrayList<>();

        public class UnbreakableSegment extends ArrayList<SubTextRun> {
            private int width;

            void complete() {
                if (isEmpty()) {
                    width = 0;
                    return;
                }

                width = 0;
                SubTextRun.CharBox box = get(0).firstCharBox;
                SubTextRun.CharBox lastBox = getLast().lastCharBox;
                while (box != null) {
                    width += box.width;
                    if (box == lastBox) break;
                    box = box.next;
                }
            }

            int getWidth() {
                return width;
            }
        }

        public void buildUnbreakableSegments(PhysicalTextLine srcLine) {
            // Build combined text
            StringBuilder sb = new StringBuilder();
            for (SubTextRun subTextRun : srcLine) {
                sb.append(subTextRun.getTextRun().getStringBuilder(),
                        subTextRun.textRunOffset,
                        subTextRun.textRunOffset + subTextRun.length);
            }
            text = sb.toString();

            if (text.isEmpty()) {
                return;
            }

            BreakIterator breakIterator = BreakIterator.getLineInstance();
            breakIterator.setText(text);

            SubTextRun currentSubTextRun = firstSubTextRun;
            UnbreakableSegment currentSegment = new UnbreakableSegment();

            int breakPos;
            while ((breakPos = breakIterator.next()) != BreakIterator.DONE) {
                // breakPos = first character of NEXT segment
                // Current segment contains characters 0..breakPos-1

                // Collect SubTextRuns that end before breakPos
                while (currentSubTextRun != null && currentSubTextRun.lastPositionInSoftPar < breakPos) {
                    currentSegment.add(currentSubTextRun);
                    currentSubTextRun = currentSubTextRun.next;
                }

                // If break falls inside current SubTextRun, split it
                if (currentSubTextRun != null
                        && currentSubTextRun.softParOffset < breakPos
                        && breakPos <= currentSubTextRun.lastPositionInSoftPar) {
                    SubTextRun remainder = currentSubTextRun.split(breakPos);
                    currentSegment.add(currentSubTextRun);
                    currentSubTextRun = remainder;
                }

                // Finish segment
                if (!currentSegment.isEmpty()) {
                    currentSegment.complete();
                    unbreakableSegments.add(currentSegment);
                    if (currentSegment.getWidth() > minWidth) {
                        minWidth = currentSegment.getWidth();
                    }
                }
                currentSegment = new UnbreakableSegment();
            }

            // Remaining SubTextRuns
            while (currentSubTextRun != null) {
                currentSegment.add(currentSubTextRun);
                currentSubTextRun = currentSubTextRun.next;
            }
            if (!currentSegment.isEmpty()) {
                currentSegment.complete();
                unbreakableSegments.add(currentSegment);
                if (currentSegment.getWidth() > minWidth) {
                    minWidth = currentSegment.getWidth();
                }
            }
        }

        // if availableWidth is negative, we are just looking for minWidth
        // srcLine is a single line built with all text runs of this SoftPar
        // it has subTextRuns with 1:1 mapping to textRuns
        // returns a new ArrayList of phyisical text lines
        public List<PhysicalTextLine> calc(PhysicalTextLine srcLine, int availableWidth) {
            List<PhysicalTextLine> result = new ArrayList<>();

            buildUnbreakableSegments(srcLine);

            // If availableWidth is negative, we're just computing minWidth
            if (availableWidth < 0) {
                return result;
            }

            PhysicalTextLine currentLine = new PhysicalTextLine();
            int currentWidth = 0;

            for (UnbreakableSegment segment : unbreakableSegments) {
                int segmentWidth = segment.getWidth();

                // Wrap if needed (but always add at least one segment per line)
                if (currentWidth + segmentWidth > availableWidth && !currentLine.isEmpty()) {
                    currentLine.complete();
                    result.add(currentLine);
                    currentLine = new PhysicalTextLine();
                    currentWidth = 0;
                }

                // Add segment's SubTextRuns to current line
                for (SubTextRun subTextRun : segment) {
                    currentLine.add(subTextRun);
                }
                currentWidth += segmentWidth;
            }

            // Finish last line
            if (!currentLine.isEmpty()) {
                currentLine.complete();
                result.add(currentLine);
            }

            return result;
        }
    }


}
