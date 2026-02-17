package com.sodol.japp.dsml.core;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.core.edit_actions.EA_TypeCharacter;
import com.sodol.japp.ui.IDrawingSurface;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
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

    protected HorizontalAlignment horizontalAlignment = HorizontalAlignment.LEFT;

    record UnbreakableSegment(int length, int width, TextRun.CharBox firstCharBox, TextRun.CharBox lastCharBox) {
    }

    class PhysicalLine extends ArrayList<TextRun.CharBox> {

        protected int index;

        // relative to the client area top
        protected int y;

        protected int absoluteX;

        protected int height;

        protected int ascent;

        protected int alignmentOffset;

        //boolean inSelection;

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

            box.physicalLine = this;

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

        public int complete(int startIndexInSoftPar) {

            int indexInSoftPar = startIndexInSoftPar;

            TextRun.CharBox charBox = get(0);
            processBoxOnComplete(null, charBox);
            charBox.indexInSoftPar = indexInSoftPar++;

            for (int i = 1; i < size(); i++) {
                charBox = get(i);
                TextRun.CharBox prevCharBox = charBox.prev;
                processBoxOnComplete(prevCharBox, charBox);
                charBox.indexInSoftPar = indexInSoftPar++;
            }

            return indexInSoftPar;
        }

        public TextRun.CharBox findCharBoxByDocX(int docX) {
            int baseX = clientArea.getLeft() + alignmentOffset;
            if (docX < baseX) {
                return null;
            }

            int x = baseX;

            for (int i = 0; i < size(); i++) {
                TextRun.CharBox charBox = get(i);
                if (docX < x + charBox.width) {
                    return charBox;
                }
                x += charBox.width;
            }

            return null;
        }

        public TextRun.CharBox findClosestCharBoxByDocX(int docX) {
            if (docX < clientArea.getLeft() + alignmentOffset) {
                return get(0);
            }

            TextRun.CharBox box = findCharBoxByDocX(docX);

            if (box == null) {
                box = getLast();
                if (box.getNext() == eol.charBoxes.first) {
                    box = eol.charBoxes.first;
                }
            }

            return box;
        }
    }

    protected ArrayList<UnbreakableSegment> unbreakableSegments = new ArrayList<>(200);

    protected final ArrayList<PhysicalLine> physicalLines = new ArrayList<>(10);

    public SoftPar(TextBlock parent, String id) {
        super(parent, id);
        initEol();
    }

    private void initEol() {
        eol = new EOL(this, null);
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
        getDocument().markContentChanged(this);  // Snapshot this SoftPar before mutation
        TextRun textRun = new TextRun(this, null);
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
            textRun.getDebugText(sb);
            sb2.append(textRun.toString() + ", ");

            textRunCount++;

            textRun = textRun.next;
        }

        textRunCount++;
        sb2.append("eol");

        text = sb.toString();

        sb2.insert(0, "Text run count: " + textRunCount + " | ");
        //log.trace(sb2.toString());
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
        while (textRun != null) {
            flag = textRun.pullParentTextStyle();
            forceCalcCharBoxWidth = forceCalcCharBoxWidth || flag;
            textRun = textRun.next;
        }
    }

    @Override
    protected void calcMinWidth() {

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

            int availableWidth = clientArea.getAvailableWidth();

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
    public void calcContentAreaDimensions() {
        ////////////////////////////

        clientArea.setActualWidth(clientArea.getAvailableWidth());

        physicalLines.clear();

        if (!isEmpty()) {
            doCalcDimensionsIfNotEmpty();
        } else {
            PhysicalLine line = new PhysicalLine(eol.charBoxes.first, eol.charBoxes.last, 10);
            physicalLines.add(line);
        }

        /////////

        int lineAbsoluteX = clientArea.getLeft();
        int lineY = 0;
        int indexInSoftPar = 0;
        int availableWidth = clientArea.getAvailableWidth();
        for (int i = 0; i < physicalLines.size(); i++) {
            PhysicalLine line = physicalLines.get(i);
            line.y = lineY;
            line.absoluteX = lineAbsoluteX;
            line.index = i;

            indexInSoftPar = line.complete(indexInSoftPar);

            // Calculate alignment offset
            int lineWidth = line.getLast().x + line.getLast().width;
            line.alignmentOffset = switch (horizontalAlignment) {
                case LEFT -> 0;
                case CENTER -> (availableWidth - lineWidth) / 2;
                case RIGHT -> availableWidth - lineWidth;
            };

            lineY += line.height;
            clientArea.actualHeight += line.height;
        }

        if (lastCharBox.prev != null) {
            lastCharBox.x = lastCharBox.prev.x + lastCharBox.prev.width;
        } else {
            lastCharBox.x = 0;
        }

        PhysicalLine lastLine = physicalLines.get(physicalLines.size() - 1);
        lastCharBox.physicalLine = lastLine;

        // if empty, the lastCharBox is processed in the line's complete
        if (!isEmpty()) {
            lastCharBox.indexInSoftPar = indexInSoftPar;
        }
    }

    @Override
    public boolean renderClientArea() {

        IDrawingSurface surface = getDocument().getDrawingSurface();

        if (document.isShowTextRuns()) {
            renderTextRunBoundaries(surface);
        }

        int y = renderClientArea.getTop();

        boolean isBoxInSelection = false;

        if (this.inSelection) {
            isBoxInSelection = true;
        }

        for (PhysicalLine line : physicalLines) {

            for (int i = 0; i < line.size(); i++) {
                TextRun.CharBox charBox = line.get(i);
                if (document.selectionRange != null && charBox == document.selectionRange.getStart()) {
                    isBoxInSelection = true;
                }
                boolean drawBackground = false;
                int bgColor = 0;
                int color = textStyle.color();

                if (isBoxInSelection) {
                    drawBackground = true;
                    bgColor = GDI32.RGB(230, 230, 230);
                    //color = GDI32.RGB(255, 255, 255);
                }


                charBox.render(surface, renderClientArea.getLeft() + line.alignmentOffset + charBox.x, y + line.y, color, drawBackground, bgColor);

                if (document.selectionRange != null && charBox == document.selectionRange.getEnd()) {
                    isBoxInSelection = false;
                }

                //x += charBox.width;
            }

            //y += line.height;
        } // for physical lines

        if (document.showEols) {
            PhysicalLine lastLine = physicalLines.getLast();
            lastCharBox.render(surface, renderClientArea.getLeft() + lastLine.alignmentOffset + lastCharBox.x, y + lastLine.y, 0, false, 0);
        }

        return true;
    }

    public void highlightMouseCharBox(TextRun.CharBox charBox) {
        charBox.render(true, GDI32.RGB(255, 255, 0));
    }


    public PhysicalLine findPhysicalLineByY(int docY) {

        int y = clientArea.getTop();

        for (int i = 0; i < physicalLines.size(); i++) {
            PhysicalLine line = physicalLines.get(i);
            if (docY > y && docY < y + line.height) {
                return line;
            }

        }

        return null;
    }

    @Override
    public TextBlockFromDocumentPoint pointToCharBox(int docX, int docY) {

        if (docY < outerArea.top || docY > outerArea.getBottom()) {
            //log.trace("pointToCharBox: {} OUT OF BOUNDS", getClass().getSimpleName());
            return null;
        }

        PhysicalLine line = findPhysicalLineByY(docY);
        if (line != null) {
            TextRun.CharBox box = line.findCharBoxByDocX(docX);
            if (box != null) {
                return new TextBlockFromDocumentPoint(this, box);
            }
        }

        return new TextBlockFromDocumentPoint(this, null);
    }

    void drawCaret(RenderContext rc) {
        if (caretBox == null) {
            return;
        }

        document.drawingSurface.fillRect(caretBox.getDrawX(), caretBox.getDrawY(), document.caretThickness, caretBox.getPhysicalLine().height, 0);
    }

    @Override
    public TextBlock onFocusReceived() {
        caretBox = this.textRuns.first.charBoxes.first;
        document.setFocusedSoftPar(this);
        return this;
    }

    public void handleTyping(char ch) {
        // Snapshot this SoftPar for undo BEFORE mutation
        getDocument().markContentChanged(this);

        if (document.deleteSelection()) {
            document.focusedSoftPar.handleTyping(ch);
            return;
        }

        TextRun inputTextRun = null;
        TextRun.CharBox charBoxToInsertAfter = null;

        if (textRuns.first == eol) {
            inputTextRun = new TextRun(this, null);
            addTextRun(inputTextRun);
        } else if (caretBox == textRuns.first.charBoxes.first) {
            inputTextRun = caretBox.getTextRun();
            if (!inputTextRun.isEditable()) {
                // First run is non-editable — create new editable run before it
                inputTextRun = new TextRun(this, null);
                textRuns.insertBefore(textRuns.first, inputTextRun);
                inputTextRun.reconnectBounds();
            } else {
                inputTextRun.insertBefore(caretBox, ch);
                return;  // Snapshot already taken at method start
            }
        } else {
            TextRun prevRun = caretBox.prev.getTextRun();
            TextRun currentRun = caretBox.getTextRun();

            if (prevRun.isEditable()) {
                inputTextRun = prevRun;
                charBoxToInsertAfter = caretBox.prev;
            } else if (currentRun.isEditable()) {
                // At boundary: prev is non-editable, current is editable
                // Insert at beginning of current run
                currentRun.insertBefore(caretBox, ch);
                return;  // Snapshot already taken at method start
            } else {
                return;  // Both non-editable
            }
        }

        if (inputTextRun.isEmpty()) {
            inputTextRun.append(ch);
        } else {
            inputTextRun.insertAfter(charBoxToInsertAfter, ch);
        }
        // Snapshot already taken at method start
    }

    public void handleKeyEvent(Event event) {

        if (event.keyCode == SWT.BS) {
            handleBackspace();
            return;
        }

        if (event.keyCode == SWT.CR) {
            parent.moveCaretDown(this, 0);
            return;
        }


        boolean isNavigation = event.keyCode == SWT.ARROW_RIGHT || event.keyCode == SWT.ARROW_LEFT
                || event.keyCode == SWT.ARROW_DOWN || event.keyCode == SWT.ARROW_UP
                || event.keyCode == SWT.HOME || event.keyCode == SWT.END;

        // Alt+" -> smart double quote
        if ((event.stateMask & SWT.ALT) != 0 && event.character == '"') {
            //handleTyping(SpecialCharsTyping.getSmartDoubleQuote(this));
            document.addEditAction(new EA_TypeCharacter(document, SpecialCharsTyping.getSmartDoubleQuote(this)));
            return;
        }

        if (!isNavigation) {
            if (event.character >= 0x20 && event.character != 0x7F) {
                //handleTyping(event.character);
                document.addEditAction(new EA_TypeCharacter(document, event.character));
            }
            return;
        }

        boolean shift = (event.stateMask & SWT.SHIFT) != 0;
        boolean ctrl = (event.stateMask & SWT.CTRL) != 0;

        if (!shift) {
            document.clearSelection();
        }

        if (shift && document.selectionAnchor == null) {
            document.selectionAnchor = caretBox;
        }

        // Ctrl+Arrow: word jumping
        if (ctrl && event.keyCode == SWT.ARROW_RIGHT) {
            handleCtrlArrowRight();
            if (shift) document.updateSelection();
            return;
        }
        if (ctrl && event.keyCode == SWT.ARROW_LEFT) {
            handleCtrlArrowLeft();
            if (shift) document.updateSelection();
            return;
        }

        switch (event.keyCode) {
            case SWT.ARROW_RIGHT -> handleArrowRight();
            case SWT.ARROW_LEFT -> handleArrowLeft();
            case SWT.ARROW_DOWN -> handleArrowDown();
            case SWT.ARROW_UP -> handleArrowUp();
            case SWT.HOME -> handleHome();
            case SWT.END -> handleEnd();
        }

        if (shift) {
            document.updateSelection();
        }
    }

    private void handleArrowRight() {
        if (caretBox == null) {
            return;
        }

        if (caretBox != lastCharBox) {
            caretBox = caretBox.next;
        } else {
            parent.moveCaretDown(this, 0);
        }
    }

    private void handleArrowLeft() {
        if (caretBox == null) {
            return;
        }
        if (caretBox != textRuns.first.charBoxes.first) {
            caretBox = caretBox.prev;
        } else {
            parent.moveCaretUp(this, -1);
        }

    }

    private void handleCtrlArrowRight() {
        if (caretBox == null) return;

        UnbreakableSegment word = findWordAt(caretBox);
        if (word != null) {
            caretBox = word.lastCharBox;
        }

        while (caretBox != lastCharBox && caretBox.next != null) {
            caretBox = caretBox.next;
            if (findWordAt(caretBox) != null) {
                return;
            }
        }

        if (caretBox == lastCharBox) {
            parent.moveCaretDown(this, 0);
        }
    }

    private void handleCtrlArrowLeft() {
        if (caretBox == null) return;

        TextRun.CharBox firstBox = textRuns.first.charBoxes.first;
        if (caretBox == firstBox) {
            parent.moveCaretUp(this, -1);
            return;
        }

        UnbreakableSegment word = findWordAt(caretBox);
        boolean atWordStart = (word != null && caretBox == word.firstCharBox);

        if (atWordStart || word == null) {
            caretBox = caretBox.prev;
        }

        while (caretBox != firstBox && findWordAt(caretBox) == null) {
            caretBox = caretBox.prev;
        }

        word = findWordAt(caretBox);
        if (word != null) {
            caretBox = word.firstCharBox;
        }
    }

    private void handleArrowDown() {

        int index = caretBox.physicalLine.index;
        if (index < physicalLines.size() - 1) {
            PhysicalLine line = physicalLines.get(index + 1);
            caretBox = line.findClosestCharBoxByDocX(caretBox.getDocX());
        } else {
            parent.moveCaretDown(this, caretBox.getDocX());
        }

    }

    private void handleArrowUp() {

        int index = caretBox.physicalLine.index;
        if (index > 0) {
            PhysicalLine line = physicalLines.get(index - 1);
            caretBox = line.findClosestCharBoxByDocX(caretBox.getDocX());
        } else {
            parent.moveCaretUp(this, caretBox.getDocX());
        }

    }

    private void handleHome() {
        if (caretBox == null) return;
        caretBox = caretBox.physicalLine.get(0);
    }

    private void handleEnd() {
        if (caretBox == null) return;
        int index = caretBox.physicalLine.index;
        if (index == physicalLines.size() - 1) {
            caretBox = lastCharBox;
        } else {
            caretBox = caretBox.physicalLine.getLast();
        }
    }

/*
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
*/

    @Override
    protected TextBlock onFocusReceived(int targetX) {

        PhysicalLine line = physicalLines.get(0);
        caretBox = line.findClosestCharBoxByDocX(targetX);
        document.focusedSoftPar = this;

        return this;
    }

    @Override
    protected TextBlock onFocusReceivedFromDown(int targetX) {

        PhysicalLine line = physicalLines.getLast();

        if (targetX < 0) {
            caretBox = lastCharBox;
        } else {
            caretBox = line.findClosestCharBoxByDocX(targetX);
        }

        document.focusedSoftPar = this;

        return this;
    }

    // ── Nearest CharBox search ────────────────────────────────────

    @Override
    public TextBlockFromDocumentPoint searchForNearestCharBoxByDocPoint(int docX, int docY) {
        if (docY < outerArea.top || docY > outerArea.getBottom()) return null;
        if (docX < outerArea.left || docX > outerArea.getRight()) return null;
        if (physicalLines.isEmpty()) return null;

        PhysicalLine line = findClosestPhysicalLineByDocY(docY);
        if (line == null) return null;

        TextRun.CharBox box = line.findClosestCharBoxByDocX(docX);
        if (box == null) return null;
        return new TextBlockFromDocumentPoint(this, box);
    }

    @Override
    public TextBlockFromDocumentPoint searchNearestCharBoxUp(int docX, int docY) {
        if (physicalLines.isEmpty()) return null;
        PhysicalLine line = physicalLines.getLast();
        TextRun.CharBox box = line.findClosestCharBoxByDocX(docX);
        if (box == null) return null;
        return new TextBlockFromDocumentPoint(this, box);
    }

    @Override
    public TextBlockFromDocumentPoint searchNearestCharBoxDown(int docX, int docY) {
        if (physicalLines.isEmpty()) return null;
        PhysicalLine line = physicalLines.get(0);
        TextRun.CharBox box = line.findClosestCharBoxByDocX(docX);
        if (box == null) return null;
        return new TextBlockFromDocumentPoint(this, box);
    }

    private PhysicalLine findClosestPhysicalLineByDocY(int docY) {
        PhysicalLine closest = null;
        int minDist = Integer.MAX_VALUE;

        for (int i = 0; i < physicalLines.size(); i++) {
            PhysicalLine line = physicalLines.get(i);
            int lineTop = clientArea.getTop() + line.y;
            int lineBottom = lineTop + line.height;

            if (docY >= lineTop && docY < lineBottom) {
                return line;
            }

            int dist = (docY < lineTop) ? lineTop - docY : docY - lineBottom;
            if (dist < minDist) {
                minDist = dist;
                closest = line;
            }
        }

        return closest;
    }


    // ── Word lookup ─────────────────────────────────────────────────

    /**
     * Finds the unbreakable segment (word) containing the given CharBox.
     * Returns null if the CharBox is a space or not found in any segment.
     */
    public UnbreakableSegment findWordAt(TextRun.CharBox charBox) {
        if (charBox.ch == ' ') return null;

        for (int i = 0; i < unbreakableSegments.size(); i++) {
            UnbreakableSegment segment = unbreakableSegments.get(i);
            TextRun.CharBox box = segment.firstCharBox;
            while (true) {
                if (box == charBox) {
                    return segment;
                }
                if (box == segment.lastCharBox) break;
                box = box.next;
            }
        }
        return null;
    }

    // ── Selection ──────────────────────────────────────────────────

    boolean isCharBoxBefore(TextRun.CharBox a, TextRun.CharBox b) {
        return a.indexInSoftPar < b.indexInSoftPar;
    }

    // ── HTML generation ──────────────────────────────────────────────

    @Override
    protected void generateHtmlBody(ToHtmlContext ctx) {
        TextRun run = textRuns.first;
        while (run != null && run != eol) {
            run.toHtml(ctx);
            run = run.next;
        }
    }

    // ── Plain text extraction ───────────────────────────────────────

    public String getPlainText() {
        StringBuilder sb = new StringBuilder();
        getPlainText(sb);
        return sb.toString();
    }

    @Override
    public void getPlainText(StringBuilder sb) {
        TextRun.CharBox current = textRuns.first.charBoxes.first;
        while (current != null && current != lastCharBox) {
            sb.append(current.ch);
            current = current.next;
        }
    }

    public void getPlainTextRange(StringBuilder sb, TextRun.CharBox from, TextRun.CharBox toExclusive) {
        TextRun.CharBox current = from;
        while (current != null && current != toExclusive) {
            if (!(current instanceof EOL.EolCharBox)) {
                sb.append(current.ch);
            }
            current = current.next;
        }
    }


    private static final int[] TEXT_RUN_COLORS = {
            GDI32.RGB(0, 0, 139),       // dark blue
            GDI32.RGB(139, 0, 0)        // dark red
    };

    private void renderTextRunBoundaries(IDrawingSurface surface) {
        int baseX = renderClientArea.getLeft();
        int baseY = renderClientArea.getTop();
        int colorIndex = 0;

        TextRun run = textRuns.first;
        while (run != null) {
            if (run instanceof EOL) {
                run = run.next;
                continue;
            }

            TextRun.CharBox firstBox = run.charBoxes.first;
            TextRun.CharBox lastBox = run.charBoxes.last;

            if (firstBox instanceof TextRun.NullCharBox) {
                colorIndex = 1 - colorIndex;
                run = run.next;
                continue;
            }

            int color = TEXT_RUN_COLORS[colorIndex];

            TextRun.CharBox box = firstBox;
            TextRun.CharBox segmentStart = box;
            PhysicalLine currentLine = box.physicalLine;

            while (true) {
                if (box.physicalLine != currentLine) {
                    drawRunSegmentRect(surface, baseX, baseY, segmentStart, box.prev, currentLine, color);
                    segmentStart = box;
                    currentLine = box.physicalLine;
                }
                if (box == lastBox) {
                    drawRunSegmentRect(surface, baseX, baseY, segmentStart, lastBox, currentLine, color);
                    break;
                }
                box = box.next;
            }

            colorIndex = 1 - colorIndex;
            run = run.next;
        }
    }

    private void drawRunSegmentRect(IDrawingSurface surface, int baseX, int baseY,
                                    TextRun.CharBox first, TextRun.CharBox last,
                                    PhysicalLine line, int color) {
        int x = baseX + line.alignmentOffset + first.x;
        int y = baseY + line.y;
        int width = last.x + last.width - first.x;
        int height = line.height;
        surface.drawRect(x, y, width, height, 1, color);
    }

    // ── Editing ───────────────────────────────────────────────────

    private void handleBackspace() {
        if (caretBox.prev == null) return;
        TextRun.CharBox target = caretBox.prev;
        if (!target.getTextRun().isEditable()) return;
        getDocument().markContentChanged(this);  // Snapshot this SoftPar before mutation
        TextRun targetRun = target.getTextRun();
        targetRun.charBoxes.remove(target);
        if (targetRun.isEmpty()) {
            textRuns.remove(targetRun);
        } else {
            targetRun.reconnectBounds();
        }
    }

    @Override
    public void handleKeyEvent(AncestorChainItem ancestorChainItem, Event event) {
        this.handleKeyEvent(event);
    }

    public void split(TextRun.CharBox charBox, SoftPar target) {
/*
        TextRun sourceRun = charBox.getTextRun();

        // Split at eol = nothing to move
        if (sourceRun == eol) return;

        // Isolate the split point to a run boundary
        TextRun firstRunToCopy;
        if (charBox == sourceRun.charBoxes.first) {
            firstRunToCopy = sourceRun;
        } else {
            firstRunToCopy = sourceRun.splitTextRunAt(charBox);
        }

        // Collect runs to copy (from firstRunToCopy up to eol, exclusive)
        ArrayList<TextRun> runsToCopy = new ArrayList<>();
        TextRun run = firstRunToCopy;
        while (run != eol) {
            runsToCopy.add(run);
            run = run.getNext();
        }

        // Copy each run into target
        for (TextRun source : runsToCopy) {
            TextRun newRun = new TextRun(target, null);

            TextRun.CharBox box = source.charBoxes.first;
            while (box != source.charBoxes.last) {
                newRun.append(box.ch);
                box = box.next;
            }
            newRun.append(box.ch);

            if (source.cascadingTextStyle != CascadingTextStyle.EMPTY) {
                newRun.setCascadingTextStyle(new CascadingTextStyle(source.cascadingTextStyle));
            }

            target.addTextRun(newRun);
        }

        // Remove source runs from this SoftPar
        for (TextRun source : runsToCopy) {
            textRuns.remove(source);
        }

        // Reconnect CharBox chain in this SoftPar
        eol.reconnectBounds();
        getDocument().markContentChanged();
*/
    }

    @Override
    public TextRun.CharBox buildBlocksInBetweenAndFindLastCharBox(int childIndex, SoftPar endSoftPar, ArrayList<BlockWithOwnHeight> target, TextRun.CharBox lastCharBox) {
        if (isEmpty()) {
            return lastCharBox;
        }
        return this.lastCharBox.prev;
    }

    @Override
    public boolean checkIntegrity(VerificationContext ctx) {
        boolean ok = true;

        boolean caretBoxFound = false;
        boolean selectionStartFound = false;
        boolean selectionEndFound = false;

        CharBoxRange selRange = document.selectionRange;
        TextRun.CharBox selStart = (selRange != null) ? selRange.getStart() : null;
        TextRun.CharBox selEnd = (selRange != null) ? selRange.getEnd() : null;

        // Walk the CharBox chain
        TextRun.CharBox box = textRuns.first.charBoxes.first;
        while (box != null) {
            if (box == caretBox) caretBoxFound = true;
            if (box == selStart) selectionStartFound = true;
            if (box == selEnd) selectionEndFound = true;

            if (box == lastCharBox) break;
            box = box.next;
        }

        // Check focusedSoftPar
        if (this == document.focusedSoftPar) {
            ctx.focusedSoftParFound = true;

            if (caretBox != null && !caretBoxFound) {
                log.error("checkIntegrity: caretBox not found in SoftPar #{}", getId());
                ok = false;
            }
        }

        // Check selectionRange pointers if they belong to this SoftPar
        if (selStart != null && selStart.getSoftPar() == this && !selectionStartFound) {
            log.error("checkIntegrity: selectionRange.start not found in SoftPar #{}", getId());
            ok = false;
        }
        if (selEnd != null && selEnd.getSoftPar() == this && !selectionEndFound) {
            log.error("checkIntegrity: selectionRange.end not found in SoftPar #{}", getId());
            ok = false;
        }

        return ok;
    }

    /**
     * Get CharBox by index in this SoftPar.
     * Index 0 is the first character.
     *
     * @param index 0-based index
     * @return CharBox at the given index, or null if out of bounds
     */
    public TextRun.CharBox getCharBoxAt(int index) {
        if (textRuns.first == null) return null;

        TextRun.CharBox box = textRuns.first.charBoxes.first;
        int i = 0;
        while (box != null && box != lastCharBox) {
            if (i == index) return box;
            box = box.next;
            i++;
        }
        if (i == index && box != null) return box;
        return null;
    }

    public TextRun.CharBox getCaretBox() {
        return caretBox;
    }

    public void setCaretBox(TextRun.CharBox box) {
        this.caretBox = box;
    }

    public void doCopyRangeToHtml(CopyToHtmlContext ctx, TextRun.CharBox start, TextRun.CharBox end) {
        if (start == lastCharBox) {
            return;
        }
        TextRun run = start.getTextRun();
        run.generateHtmlOpenTag(ctx);
        TextRun.CharBox box = start;
        while (box != run.charBoxes.last.next && box != end.next) {
            ctx.append(box.ch);
            box = box.next;
        }
        run.generateHtmlCloseTag(ctx);

        if (start.getTextRun() == end.getTextRun()) {
            return;
        }

        run = run.next;
        while (run != end.getTextRun()) {
            run.toHtml(ctx);
            run = run.next;
        }

        if (end == lastCharBox) {
            return;
        }

        run.generateHtmlOpenTag(ctx);
        box = run.charBoxes.first;
        while (box != end.next) {
            ctx.append(box.ch);
            box = box.next;
        }
        run.generateHtmlCloseTag(ctx);

    }

    @Override
    public void copyRangeToHtml(CopyToHtmlContext ctx) {
        generateHtmlOpenTag(ctx);

        if (!ctx.isCommonAncestorReached) {
            // Single SoftPar case
            if (ctx.range.start.getSoftPar() != this || ctx.range.end.getSoftPar() != this) {
                log.error("Must be this SoftPar");
                return;
            }

            doCopyRangeToHtml(ctx, ctx.range.start, ctx.range.end);
        } else {
            // Multi-SoftPar case
            switch (ctx.state) {
                case START_CHAIN -> doCopyRangeToHtml(ctx, ctx.range.start, lastCharBox);
                case MIDDLE -> toHtml(ctx);
                case END_CHAIN -> doCopyRangeToHtml(ctx, textRuns.first.charBoxes.first, ctx.range.end);
            }
        }

        generateHtmlCloseTag(ctx);
    }

    @Override
    public SoftPar deepCopy(TextBlock targetParent) {
        SoftPar result = new SoftPar(targetParent, null);

        TextRun run = textRuns.first;
        while (run != eol) {
            TextRun copy = run.deepCopy(result);
            result.addTextRun(copy);
            run = run.next;
        }

        return result;
    }

    @Override
    public void pasteAsCommonAncestor(PasteContext ctx) {
        String s = ctx.range.start.getSoftPar().getPlainText();
        log.info(s);
    }

    public HorizontalAlignment getHorizontalAlignment() {
        return horizontalAlignment;
    }

    public void setHorizontalAlignment(HorizontalAlignment alignment) {
        this.horizontalAlignment = alignment;
    }

    @Override
    public Map<String, String> getAttributes(ToHtmlContext ctx) {
        Map<String, String> result = super.getAttributes(ctx);
        if (horizontalAlignment != HorizontalAlignment.LEFT) {
            appendStyleProperty(result, "text-align: " + horizontalAlignment.name().toLowerCase() + ";");
        }
        return result;
    }
}
