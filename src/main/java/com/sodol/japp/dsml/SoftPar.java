package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;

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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    /**
     * Maps each SubTextRun to the PhysicalTextLine it belongs to. Rebuilt after layout.
     */
    protected Map<SubTextRun, PhysicalTextLine> subTextRunToLine = new HashMap<>();

    /**
     * Absolute X where text content starts (left indent + border). Set during doCalcDimensions.
     */
    protected int contentStartX;

    /**
     * Caret position — the CharBox the caret is after. Null = position 0 (before first character).
     * Derived cache — only valid between layout passes. Use setCaretCharBox() to update.
     */
    protected TextRun.CharBox caretCharBox;

    /**
     * Durable caret position. -1 = not caret owner. 0 = before first char. N = after N-th char (1-based).
     */
    protected int caretOffset = -1;

    public SoftPar(StructuralBlock parent) {
        super(parent);
        add(new EOL(this));
    }

    @Override
    public TextBlock onFocusReceived() {
        setCaretCharBox(null); // position 0 — before first character
        return this;
    }

    public boolean handleKeyEvent(Event event) {
        return switch (event.keyCode) {
            case SWT.ARROW_RIGHT -> {
                handleArrowRight();
                yield false;
            }
            case SWT.ARROW_LEFT -> {
                handleArrowLeft();
                yield false;
            }
            case SWT.ARROW_DOWN -> {
                handleArrowDown();
                yield false;
            }
            case SWT.ARROW_UP -> {
                handleArrowUp();
                yield false;
            }
            case SWT.BS -> handleBackspace();
            case SWT.DEL -> handleDelete();
            default -> {
                if (event.character >= 0x20 && event.character != 0x7F) {
                    yield handleCharacterInput(event.character);
                }
                yield false;
            }
        };
    }

    private void handleArrowRight() {
        if (caretCharBox == null) {
            // Position 0 → move to first CharBox
            if (firstSubTextRun != null) {
                setCaretCharBox(firstSubTextRun.firstCharBox);
            }
        } else if (caretCharBox.next != null) {
            setCaretCharBox(caretCharBox.next);
        } else {
            parent.moveCaretDown(this, 0);
        }
    }

    private void handleArrowLeft() {
        if (caretCharBox == null) {
            parent.moveCaretUp(this, Integer.MAX_VALUE);
            return;
        }
        setCaretCharBox(caretCharBox.prev); // null means back to position 0
    }

    private void handleArrowDown() {
        int lineIndex = getCaretLineIndex();
        int targetX = getCaretX();
        if (lineIndex >= lines.size() - 1) {
            parent.moveCaretDown(this, targetX);
            return;
        }
        setCaretCharBox(findClosestCharBox(lines.get(lineIndex + 1), targetX));
    }

    private void handleArrowUp() {
        int lineIndex = getCaretLineIndex();
        int targetX = getCaretX();
        if (lineIndex <= 0) {
            parent.moveCaretUp(this, targetX);
            return;
        }
        setCaretCharBox(findClosestCharBox(lines.get(lineIndex - 1), targetX));
    }

    private int getCaretLineIndex() {
        if (caretCharBox == null) {
            return 0;
        }
        PhysicalTextLine line = subTextRunToLine.get(caretCharBox.subTextRun);
        return lines.indexOf(line);
    }

    private int getCaretX() {
        if (caretCharBox == null) {
            return 0;
        }
        return caretCharBox.x + caretCharBox.width;
    }

    /**
     * Find the CharBox on the given line whose "after" position (right edge)
     * is closest to targetX. Returns null if position 0 is closest.
     */
    private TextRun.CharBox findClosestCharBox(PhysicalTextLine line, int targetX) {
        TextRun.CharBox box = line.get(0).firstCharBox;
        TextRun.CharBox lastBox = line.getLast().lastCharBox;

        TextRun.CharBox best = null;
        int bestDist = targetX; // distance from position 0 (x=0) to targetX

        while (true) {
            int rightEdge = box.x + box.width;
            int dist = Math.abs(rightEdge - targetX);
            if (dist < bestDist) {
                best = box;
                bestDist = dist;
            }
            if (box == lastBox) break;
            box = box.next;
        }

        return best;
    }

    public void acceptFocusAtFirstLine(int targetX) {
        setCaretCharBox(findClosestCharBox(lines.get(0), targetX));
    }

    public void acceptFocusAtLastLine(int targetX) {
        setCaretCharBox(findClosestCharBox(lines.get(lines.size() - 1), targetX));
    }

    private void setCaretCharBox(TextRun.CharBox box) {
        caretCharBox = box;
        if (box == null) {
            caretOffset = 0;
        } else {
            caretOffset = box.subTextRun.softParOffset
                    + (box.charIndex - box.subTextRun.textRunOffset) + 1;
        }
    }

    private TextRun.CharBox getCharBoxAtSoftParOffset(int offset) {
        if (offset <= 0 || firstSubTextRun == null) return null;
        TextRun.CharBox box = firstSubTextRun.firstCharBox;
        for (int i = 1; i < offset; i++) {
            if (box.next == null) break;
            box = box.next;
        }
        return box;
    }

    private boolean isEolOnly() {
        return textRuns.size() == 1 && textRuns.get(0) instanceof EOL;
    }

    private boolean handleCharacterInput(char ch) {
        if (isEolOnly()) {
            return handleCharacterInputIntoEmptySoftPar(ch);
        }
        TextRun textRun;
        int insertPos;
        if (caretCharBox != null) {
            textRun = caretCharBox.subTextRun.textRun;
            insertPos = caretCharBox.charIndex + 1;
        } else {
            textRun = textRuns.get(0);
            insertPos = 0;
        }
        caretOffset++;
        textRun.getStringBuilder().insert(insertPos, ch);
        return true;
    }

    private boolean handleCharacterInputIntoEmptySoftPar(char ch) {
        TextRun tr = new TextRun(this);
        tr.setLogicalFontData(getLogicalFontData());
        tr.getStringBuilder().append(ch);
        caretOffset = 1;
        return true;
    }

    private boolean handleBackspace() {
        if (caretCharBox == null) return false;
        TextRun textRun = caretCharBox.subTextRun.textRun;
        textRun.getStringBuilder().deleteCharAt(caretCharBox.charIndex);
        caretOffset--;
        cleanupEmptyTextRun(textRun);
        return true;
    }

    private boolean handleDelete() {
        TextRun.CharBox target;
        if (caretCharBox == null) {
            if (isEolOnly()) return false;
            target = firstSubTextRun.firstCharBox;
        } else if (caretCharBox.next != null) {
            target = caretCharBox.next;
        } else {
            return false;
        }
        TextRun textRun = target.subTextRun.textRun;
        textRun.getStringBuilder().deleteCharAt(target.charIndex);
        // caretOffset unchanged
        cleanupEmptyTextRun(textRun);
        return true;
    }

    private void cleanupEmptyTextRun(TextRun textRun) {
        if (textRun.getLength() > 0) return;
        textRuns.remove(textRun);
        if (textRuns.isEmpty()) {
            new EOL(this);
        }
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

        // Restore caretCharBox from durable caretOffset after CharBox rebuild
        if (caretOffset >= 0) {
            caretCharBox = getCharBoxAtSoftParOffset(caretOffset);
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
        this.absoluteY = rc.y;

        this.contentStartX = rc.leftIndent.peek();
        if (showBorder) {
            contentStartX += getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin();
        }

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

        // Build SubTextRun → PhysicalTextLine lookup
        subTextRunToLine.clear();
        for (PhysicalTextLine line : lines) {
            for (SubTextRun str : line) {
                subTextRunToLine.put(str, line);
            }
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

        rc.y += this.height;

        return rc;
    }

    @Override
    public void processMouseInput(MouseInputData inputData) {
        if (inputData.mouseY < absoluteY || inputData.mouseY >= absoluteY + height) {
            return;
        }

        // Find hit line by Y
        int lineY = absoluteY;
        if (showBorder) {
            lineY += getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
        }

        PhysicalTextLine hitLine = null;
        for (PhysicalTextLine line : lines) {
            if (inputData.mouseY >= lineY && inputData.mouseY < lineY + line.height) {
                hitLine = line;
                break;
            }
            lineY += line.height;
        }
        if (hitLine == null) return;

        // Find hit CharBox by X
        int localMouseX = inputData.mouseX - contentStartX;

        TextRun.CharBox box = hitLine.get(0).firstCharBox;
        TextRun.CharBox lastBox = hitLine.getLast().lastCharBox;
        while (box != null) {
            if (localMouseX >= box.x && localMouseX < box.x + box.width) {
                getDocument().mouseHitCharBox = box;
                return;
            }
            if (box == lastBox) break;
            box = box.next;
        }
    }

    @Override
    void render(RenderContext rc) {
        int lineY = rc.y;

        if (showBorder) {
            drawBlockBorder(rc);
            lineY += getDocument().getBorderLineThickness() + getDocument().getBorderTitleHeight();
        }

        int startX = rc.x;
        if (!rc.leftIndent.isEmpty()) {
            startX += rc.leftIndent.peek();
        }

        if (showBorder) {
            startX += getDocument().getBorderLineThickness() + getDocument().getLeftBorderMargin();
        }

        int caretLineY = -1;
        int caretLineHeight = 0;

        for (PhysicalTextLine line : lines) {
            if (getDocument().hasFocusInPrinciple && getDocument().focusedSoftPar == this && caretLineY < 0) {
                if (isCaretOnLine(line)) {
                    caretLineY = lineY;
                    caretLineHeight = line.height;
                }
            }
            line.render(lineY, startX);
            lineY += line.height;
        }

        // Draw caret
        if (caretLineY >= 0 && getDocument().caretVisible) {
            int caretX;
            if (caretCharBox == null) {
                caretX = startX;
            } else {
                caretX = startX + caretCharBox.x + caretCharBox.width;
            }
            IDrawingSurface surface = getDocument().getDrawingSurface();
            surface.fillRect(caretX, caretLineY, getDocument().caretThickness, caretLineHeight, GDI32.RGB(0, 0, 0));
        }

        rc.y += this.height;
    }

    private boolean isCaretOnLine(PhysicalTextLine line) {
        if (caretCharBox == null) {
            // Position 0 — caret is on the first line
            return line == lines.get(0);
        }
        return subTextRunToLine.get(caretCharBox.subTextRun) == line;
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

    /**
     * Backward compatibility wrapper — wraps fontData in a fresh ParsingContext.
     */
    public void parseMarkdownNode(com.vladsch.flexmark.util.ast.Node node, LogicalFontData fontData) {
        parseMarkdownNode(node, new ParsingContext(fontData));
    }

    public void parseMarkdownNode(com.vladsch.flexmark.util.ast.Node node, ParsingContext ctx) {
        if (node instanceof Text text) {
            String chars = text.getChars().unescape();
            if (!chars.isEmpty()) {
                ctx.createTextRun(this).append(chars);
            }
        } else if (node instanceof Code code) {
            String literal = code.getText().toString();
            if (!literal.isEmpty()) {
                ctx.pushCode();
                ctx.createTextRun(this).append(literal);
                ctx.pop();
            }
        } else if (node instanceof Emphasis) {
            ctx.pushItalic();
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, ctx);
            }
            ctx.pop();
        } else if (node instanceof StrongEmphasis) {
            ctx.pushBold();
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, ctx);
            }
            ctx.pop();
        } else if (node instanceof com.vladsch.flexmark.ext.gfm.strikethrough.Strikethrough) {
            ctx.pushStrikethrough();
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, ctx);
            }
            ctx.pop();
        } else if (node instanceof Link) {
            ctx.push(new LogicalFontData(ctx.getFontData())
                    .setColor(GDI32.RGB(0, 0, 238))
                    .setUnderline(true));
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, ctx);
            }
            ctx.pop();
        } else if (node instanceof com.vladsch.flexmark.ext.footnotes.Footnote fn) {
            com.vladsch.flexmark.ext.footnotes.FootnoteBlock fb = fn.getFootnoteBlock();
            String label = String.valueOf(fb != null ? fb.getFootnoteOrdinal() + 1 : 0);
            ctx.pushSuperscript();
            ctx.push(new LogicalFontData(ctx.getFontData()).setColor(GDI32.RGB(0, 0, 238)));
            ctx.createTextRun(this).append(label);
            ctx.pop();
            ctx.pop();
        } else if (node instanceof AutoLink al) {
            ctx.push(new LogicalFontData(ctx.getFontData())
                    .setColor(GDI32.RGB(0, 0, 238))
                    .setUnderline(true));
            ctx.createTextRun(this).append(al.getText().unescape());
            ctx.pop();
        } else if (node instanceof MailLink ml) {
            ctx.push(new LogicalFontData(ctx.getFontData())
                    .setColor(GDI32.RGB(0, 0, 238))
                    .setUnderline(true));
            ctx.createTextRun(this).append(ml.getText().unescape());
            ctx.pop();
        } else if (node instanceof LinkRef) {
            ctx.push(new LogicalFontData(ctx.getFontData())
                    .setColor(GDI32.RGB(0, 0, 238))
                    .setUnderline(true));
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, ctx);
            }
            ctx.pop();
        } else if (node instanceof Image img) {
            ctx.push(new LogicalFontData(ctx.getFontData())
                    .setColor(GDI32.RGB(128, 128, 128))
                    .setItalic(true));
            String alt = img.getText().toString();
            ctx.createTextRun(this).append("[Image: " + alt + "]");
            ctx.pop();
        } else if (node instanceof ImageRef ir) {
            ctx.push(new LogicalFontData(ctx.getFontData())
                    .setColor(GDI32.RGB(128, 128, 128))
                    .setItalic(true));
            String alt = ir.getText().toString();
            ctx.createTextRun(this).append("[Image: " + alt + "]");
            ctx.pop();
        } else if (node instanceof com.vladsch.flexmark.ext.gfm.strikethrough.Subscript) {
            ctx.pushSubscript();
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, ctx);
            }
            ctx.pop();
        } else if (node instanceof com.vladsch.flexmark.ext.superscript.Superscript) {
            ctx.pushSuperscript();
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, ctx);
            }
            ctx.pop();
        } else if (node instanceof com.sodol.japp.dsml.flexmark.Highlight) {
            ctx.pushHighlight();
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, ctx);
            }
            ctx.pop();
        } else if (node instanceof TextBase) {
            for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                parseMarkdownNode(child, ctx);
            }
        } else if (node instanceof com.vladsch.flexmark.ext.attributes.AttributesNode) {
            // Metadata node ({#id .class}) — produces no visible output
        } else if (node instanceof SoftLineBreak) {
            ctx.createTextRun(this).append(" ");
        } else {
            String text = extractPlainText(node);
            if (!text.isEmpty()) {
                ctx.createTextRun(this).append(text);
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

        TextRun.CharBox firstCharBox;
        TextRun.CharBox lastCharBox;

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
            TextRun.CharBox newLastCharBox = this.firstCharBox;
            for (int i = 1; i < localSplit; i++) {
                newLastCharBox = newLastCharBox.next;
            }
            TextRun.CharBox remainderFirstCharBox = newLastCharBox.next;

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
            TextRun.CharBox previousCharBox = null;
            if (previous != null) {
                previousCharBox = previous.lastCharBox;
            }
            for (int i = 0; i < length; i++) {
                char ch = getTextRun().getStringBuilder().charAt(i);
                TextRun.CharBox box = textRun.createCharBox(this, ch);
                box.charIndex = textRunOffset + i;
                int bg = textRun.getBackgroundColor();
                if (bg >= 0) box.backgroundColor = bg;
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

        public void render(int y, int startX) {

            TextRun.CharBox box = get(0).firstCharBox;
            IDrawingSurface surface = getDocument().getDrawingSurface();
            boolean highlight = getDocument().highlightMousePosition;
            TextRun.CharBox hitCharBox = getDocument().mouseHitCharBox;

            while (box != getLast().lastCharBox) {
                if (highlight && box == hitCharBox) {
                    surface.fillRect(startX + box.x, y, box.width, height, GDI32.RGB(173, 216, 230));
                    getDocument().mouseHitCharBox = null;
                    hitCharBox = null;
                }
                box.render(surface, startX + box.x, y);
                box = box.next;
            }
            if (highlight && box == hitCharBox) {
                surface.fillRect(startX + box.x, y, box.width, height, GDI32.RGB(173, 216, 230));
                getDocument().mouseHitCharBox = null;
                hitCharBox = null;
            }
            box.render(surface, startX + box.x, y);

        }

        public void processBoxOnComplete(TextRun.CharBox prevCharBox, TextRun.CharBox box) {
            int shift = box.getBaselineShift();
            int effectiveAscent = box.fontRef.getAscent() + Math.max(0, -shift);
            if (effectiveAscent > ascent) ascent = effectiveAscent;

            int effectiveHeight = box.fontRef.getCellHeight() + Math.abs(shift);
            if (effectiveHeight > height) height = effectiveHeight;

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

            TextRun.CharBox box = get(0).firstCharBox;

            TextRun.CharBox prevCharBox = null;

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
                box.yOffset = ascent - box.fontRef.getAscent() + box.getBaselineShift();
                box = box.next;
            }
            box.yOffset = ascent - box.fontRef.getAscent() + box.getBaselineShift();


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
                TextRun.CharBox box = get(0).firstCharBox;
                TextRun.CharBox lastBox = getLast().lastCharBox;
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
