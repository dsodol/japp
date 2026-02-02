package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;

import com.sodol.japp.ui.FontStyle;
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

    Note: DO NOT INSERT METHODS. ADD THEM TO THE END OF THE BODY.
 */

public class SoftPar extends BlockWithOwnHeight {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected DoubleLinkedList<TextRun> textRuns = new DoubleLinkedList<>();

    protected EOL eol;
    protected TextRun.CharBox lastCharBox;

    protected boolean forceCalcCharBoxWidth = true;
    protected boolean forceCalcMinWidth = true;

    protected int lastWidth = -1;

    // for debugging only
    protected String text;

    protected TextRun.CharBox caretBox;

    record UnbreakableSegment(int length, int width, TextRun.CharBox firstCharBox, TextRun.CharBox lastCharBox) {
    }

    class PhysicalLine extends ArrayList<TextRun.CharBox> {

        protected int index;

        protected int y;

        protected int absoluteX;

        protected int height;

        protected int ascent;

        public PhysicalLine(TextRun.CharBox first, TextRun.CharBox last, int len) {
            super(len);
            TextRun.CharBox charBox = first;
            while (charBox != last) {
                add(charBox);
                charBox = charBox.next;
            }
            add(charBox);
        }

        public void processBoxOnComplete(TextRun.CharBox prevCharBox, TextRun.CharBox box) {
            TextRun textRun = box.getTextRun();
            int shift = 0;
            int effectiveAscent = textRun.fontRef.getAscent() + Math.max(0, -shift);
            if (effectiveAscent > ascent) ascent = effectiveAscent;

            int effectiveHeight = textRun.fontRef.getCellHeight() + Math.abs(shift);
            if (effectiveHeight > height) height = effectiveHeight;

            if (prevCharBox != null) {
                box.x = prevCharBox.x + prevCharBox.width;
            } else {
                box.x = 0;
            }
        }

        public void complete() {

            TextRun.CharBox charBox = get(0);
            processBoxOnComplete(null, charBox);
            charBox.absoluteX = absoluteX + charBox.x;
            charBox.absoluteY = y;

            for (int i = 1; i < size(); i++) {
                charBox = get(i);
                TextRun.CharBox prevCharBox = charBox.prev;
                processBoxOnComplete(prevCharBox, charBox);
                charBox.physicalLineIndex = index;
                charBox.absoluteX = absoluteX + charBox.x;
                charBox.absoluteY = y;
            }

        }
    }

    protected ArrayList<UnbreakableSegment> unbreakableSegments = new ArrayList<>(200);

    protected final ArrayList<PhysicalLine> physicalLines = new ArrayList<>(10);

    public SoftPar(TextBlock parent) {
        super(parent);
        eol = new EOL(this, false);
        textRuns.setFirst(eol);
        textRuns.setLast(eol);
        lastCharBox = eol.charBoxes.first;
    }

    public void addTextRun(TextRun textRun) {
        textRuns.insertBefore(eol, textRun);
        textRun.reconnectBounds();
        //textRun.charBoxes.last.next = eol.charBoxes.first;
        //eol.charBoxes.first.prev = textRun.charBoxes.last;
    }

    public void setText(String s) {
        TextRun textRun = new TextRun(this, false);
        textRun.append(s);
        addTextRun(textRun);
    }

    public boolean isEmpty() {
        return textRuns.first == eol;
    }

    protected void buildUbreakableSegments() {
        unbreakableSegments.clear();

        if (isEmpty()) {
            return;
        }

        TextRun.CharBox charBox = textRuns.first.charBoxes.first;

        int width = charBox.width;

        // advance. Since we checked for empty before, at least one charbox exists before the last

        TextRun.CharBox firstCharBox = charBox;

        charBox = charBox.next;
        int len = 1;

        while (charBox != lastCharBox) {
            if (charBox.ch == ' ') {
                unbreakableSegments.add(new UnbreakableSegment(len, width, firstCharBox, charBox.prev));
                firstCharBox = charBox;
                len = 0;
                width = 0;
            }

            width += charBox.width;
            len++;
            charBox = charBox.next;
        }

        unbreakableSegments.add(new UnbreakableSegment(len, width, firstCharBox, charBox.prev));
    }

    protected void calcDebugText() {
        StringBuilder sb = new StringBuilder();

        StringBuilder sb2 = new StringBuilder();

        int textRunCount = 0;

        TextRun textRun = textRuns.first;
        while (textRun != eol) {
            textRun.getText(sb);
            sb2.append(textRun.toString() + ", ");

            textRunCount++;

            textRun = textRun.next;
        }

        textRunCount++;
        sb2.append("eol");

        text = sb.toString();

        sb2.insert(0, "Text run count: " + textRunCount + " | ");
        log.trace(sb2.toString());
    }

    protected void calcCharBoxesWidths() {
        //if (forceCalcCharBoxWidth) {
        TextRun.CharBox charBox = textRuns.first.charBoxes.first;
        while (charBox != lastCharBox) {
            charBox.calcWidth();
            charBox = charBox.next;
        }
        forceCalcCharBoxWidth = false;
        //}

    }

    protected void pullTextStyles() {
        // pull parent text style for this softpar and all children. If there is any change in
        // text style, recalc the width of the charboxes
        boolean flag;
        flag = pullParentTextStyle();
        forceCalcCharBoxWidth = forceCalcCharBoxWidth || flag;

        TextRun textRun = textRuns.first;
        while (textRun != eol) {
            flag = textRun.pullParentTextStyle();
            forceCalcCharBoxWidth = forceCalcCharBoxWidth || flag;
            textRun = textRun.next;
        }
    }

    @Override
    protected void calcMinWidth(RenderContext rc) {

        calcDebugText();

        pullTextStyles();

        calcCharBoxesWidths();

        minWidth = 0;

        ///////////////

        buildUbreakableSegments();

        int totalWidth = 0;

        for (int i = 0; i < unbreakableSegments.size(); i++) {
            UnbreakableSegment unbreakableSegment = unbreakableSegments.get(i);
            if (minWidth < unbreakableSegment.width) {
                minWidth = unbreakableSegment.width;
            }
            totalWidth += unbreakableSegment.width;
        }

        if (getWordWrapEnabled()) {
        } else {
            minWidth = totalWidth;
        }

        if (showBorder) {
            minWidth += getBorderW();
        }

    }

    protected void doCalcDimensionsIfNotEmpty() {

        if (getWordWrapEnabled()) {

            int availableWidth = width;
            if (showBorder) {
                availableWidth -= getBorderW();
            }

            UnbreakableSegment segment = unbreakableSegments.get(0);
            TextRun.CharBox firstCharBoxInLine = segment.firstCharBox;
            int lineWidth = segment.width;
            int len = segment.length;

            int i = 1;

            while (i < unbreakableSegments.size()) {
                UnbreakableSegment nextSegment = unbreakableSegments.get(i);

                if (lineWidth + nextSegment.width > availableWidth) {
                    PhysicalLine line = new PhysicalLine(firstCharBoxInLine, segment.lastCharBox, len);
                    physicalLines.add(line);
                    firstCharBoxInLine = nextSegment.firstCharBox;
                    len = nextSegment.length();
                    lineWidth = nextSegment.width;
                } else {
                    len += nextSegment.length;
                    lineWidth += nextSegment.width;
                }

                segment = nextSegment;
                i++;
            }

            PhysicalLine line = new PhysicalLine(firstCharBoxInLine, segment.lastCharBox, len);
            physicalLines.add(line);


        } else {
            PhysicalLine line = new PhysicalLine(textRuns.first.charBoxes.first, lastCharBox.prev, 100);
            physicalLines.add(line);
        }

    }

    @Override
    public RenderContext doCalcDimensions(RenderContext rc) {

        this.absoluteY = rc.y;

        width = rc.width - rc.leftIndent.peek() - rc.rightIndent.peek() - 1;

        if (width < minWidth) {
            width = minWidth;
        }

        ///// min height

        height = 0;

        if (showBorder) {
            height += getBorderH();
        }

        ////////////////////////////

        physicalLines.clear();

        if (!isEmpty()) {
            doCalcDimensionsIfNotEmpty();
        } else {
            PhysicalLine line = new PhysicalLine(eol.charBoxes.first, eol.charBoxes.last, 10);
            physicalLines.add(line);
        }

        /////////

        int lineAbsoluteX = rc.leftIndent.peek() + getEffectiveLeftIndent();
        int lineY = absoluteY + getEffectiveTopIndent();
        for (int i = 0; i < physicalLines.size(); i++) {
            PhysicalLine line = physicalLines.get(i);
            line.y = lineY;
            line.absoluteX = lineAbsoluteX;
            line.index = i;

            line.complete();

            lineY += line.height;
            height += line.height;
        }

        if (lastCharBox.prev != null) {
            lastCharBox.x = lastCharBox.prev.x + lastCharBox.prev.width;
        } else {
            lastCharBox.x = 0;
        }

        lastCharBox.absoluteX = lineAbsoluteX + lastCharBox.x;
        PhysicalLine lastLine = physicalLines.get(physicalLines.size() - 1);
        lastCharBox.absoluteY = lastLine.y;

        rc.y += this.height;

        return rc;
    } // doCalcDimensions

    @Override
    void render(RenderContext rc) {

        if (showBorder) {
            drawBlockBorder(rc);
        }

        int y = rc.y + getEffectiveTopIndent();

        IDrawingSurface surface = getDocument().drawingSurface;

        int startX = rc.x + getEffectiveLeftIndent();
        if (!rc.leftIndent.isEmpty()) {
            startX += rc.leftIndent.peek();
        }


        for (PhysicalLine line : physicalLines) {

            int x = startX;

            for (int i = 0; i < line.size(); i++) {
                TextRun.CharBox charBox = line.get(i);
                charBox.render(surface, x, y);
                x += charBox.width;
            }

            y += line.height;
        }

        rc.y += this.height;
    }

    @Override
    public TextBlockFromScreenPoint pointToCharBox(int docX, int docY) {
        log.trace("SoftPar.pointToCharBox: docX={} docY={} absoluteY={} height={} lines={}",
                docX, docY, absoluteY, height, physicalLines.size());

        // Level 1: binary search for physical line by Y (line.y is document-space)
        int lo = 0;
        int hi = physicalLines.size() - 1;
        PhysicalLine hitLine = null;

        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            PhysicalLine line = physicalLines.get(mid);
            if (docY < line.y) {
                hi = mid - 1;
            } else if (docY >= line.y + line.height) {
                lo = mid + 1;
            } else {
                hitLine = line;
                break;
            }
        }

        if (hitLine == null) {
            if (!physicalLines.isEmpty()) {
                PhysicalLine first = physicalLines.get(0);
                PhysicalLine last = physicalLines.get(physicalLines.size() - 1);
                log.trace("SoftPar.pointToCharBox: NO LINE HIT. firstLine.y={} lastLine.y={} lastLine.bottom={}",
                        first.y, last.y, last.y + last.height);
            }
            return new TextBlockFromScreenPoint(this, null);
        }

        log.trace("SoftPar.pointToCharBox: hitLine index={} y={} height={} size={}", hitLine.index, hitLine.y, hitLine.height, hitLine.size());

        // Level 2: binary search for CharBox by X (charBox.absoluteX is document-space)
        lo = 0;
        hi = hitLine.size() - 1;

        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            TextRun.CharBox charBox = hitLine.get(mid);
            if (docX < charBox.absoluteX) {
                hi = mid - 1;
            } else if (docX >= charBox.absoluteX + charBox.width) {
                lo = mid + 1;
            } else {
                log.trace("SoftPar.pointToCharBox: HIT charBox ch='{}' absoluteX={}", charBox.ch, charBox.absoluteX);
                return new TextBlockFromScreenPoint(this, charBox);
            }
        }

        if (hitLine.size() > 0) {
            TextRun.CharBox first = hitLine.get(0);
            TextRun.CharBox last = hitLine.get(hitLine.size() - 1);
            log.trace("SoftPar.pointToCharBox: NO CHARBOX HIT. docX={} firstBox.absoluteX={} lastBox.absoluteX={} lastBox.right={}",
                    docX, first.absoluteX, last.absoluteX, last.absoluteX + last.width);
        }

        return new TextBlockFromScreenPoint(this, null);
    }

    void drawCaret(RenderContext rc) {
        if (caretBox == null) {
            return;
        }

        Document doc = getDocument();
        int screenX = caretBox.absoluteX + rc.x;
        int screenY = caretBox.absoluteY + rc.y;
        doc.drawingSurface.fillRect(screenX, screenY, doc.caretThickness, physicalLines.get(caretBox.physicalLineIndex).height, 0);

    }

    @Override
    public TextBlock onFocusReceived() {
        caretBox = this.textRuns.first.charBoxes.first;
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
            //case SWT.BS -> handleBackspace();
            //case SWT.DEL -> handleDelete();
            default -> {
                //if (event.character >= 0x20 && event.character != 0x7F) {
                //    yield handleCharacterInput(event.character);
                //}
                yield false;
            }
        };
    }

    private void handleArrowRight() {
        if (caretBox == null) {
            return;
        }

        if (caretBox != lastCharBox) {
            caretBox = caretBox.next;
        }
    }

    private void handleArrowLeft() {
        if (caretBox == null) {
            return;
        }
        if (caretBox != textRuns.first.charBoxes.first) {
            caretBox = caretBox.prev;
        }

    }

    private void handleArrowDown() {

        int index = caretBox.physicalLineIndex;
        if (index < physicalLines.size() - 1) {
            index++;
            caretBox = findClosestCharBoxByX(index, caretBox.absoluteX);
        } else {
            parent.moveCaretDown(this, caretBox.absoluteX);
        }

    }

    private void handleArrowUp() {

        int index = caretBox.physicalLineIndex;
        if (index > 0) {
            index--;
            caretBox = findClosestCharBoxByX(index, caretBox.absoluteX);
        } else {
            parent.moveCaretUp(this, caretBox.absoluteX);
        }


    }

    TextRun.CharBox findClosestCharBoxByX(int physicalLineIndex, int targetAbsoluteX) {
        PhysicalLine line = physicalLines.get(physicalLineIndex);

        int lo = 0;
        int hi = line.size() - 1;

        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            TextRun.CharBox box = line.get(mid);

            if (targetAbsoluteX < box.absoluteX) {
                hi = mid - 1;
            } else if (targetAbsoluteX >= box.absoluteX + box.width) {
                lo = mid + 1;
            } else {
                return box;
            }
        }

        if (targetAbsoluteX < line.get(0).absoluteX) {
            return line.get(0);
        }

        if (physicalLineIndex == physicalLines.size() - 1) {
            return lastCharBox;
        }

        return line.get(line.size() - 1);
    }

    @Override
    protected TextBlock onFocusReceived(int targetX) {
        caretBox = findClosestCharBoxByX(0, targetX);
        document.focusedSoftPar = this;
        return this;
    }

    @Override
    protected TextBlock onFocusReceivedFromDown(int targetX) {
        caretBox = findClosestCharBoxByX(physicalLines.size() - 1, targetX);
        document.focusedSoftPar = this;
        return this;
    }

}
