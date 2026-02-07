package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.cascading_text_style.CTS_Field_Enum;
import com.sodol.japp.dsml.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.dsml.cascading_text_style.TextStyle;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

import com.sodol.japp.ui.FontStyle;
import com.sodol.japp.dsml.md_parser_old_do_not_use.MD_Parser;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

/*

    DSML (DS Markup Language) document designed to be used in DS ML editor.
    Since it's pirpose is to serve as model for the editor, the data and
    presentation are closely coupled by design.

 */


public class Document extends StructuredSemanticBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final DsmlIdGenerator dsmlIdGenerator = new DsmlIdGenerator();
    //protected final DS_Canvas dsCanvas;
    //protected final CharGrid charGrid = new CharGrid();

    protected IFontRef borderTitleFontRef;

    protected IDrawingSurface drawingSurface;

    protected boolean highlightMousePosition;
    protected boolean showEols = true;
    protected boolean showTextRuns;

    // we need selection anchor because it is possible that we are in selection mode but
    // selection is empty: when the caret box == selectionAnchor
    // in selection mode == selectionAnchor!=null
    protected TextRun.CharBox selectionAnchor;
    protected TextRun.CharBox selectionStart;
    protected TextRun.CharBox selectionEnd;

    private final ArrayList<BlockWithOwnHeight> markedBlocks = new ArrayList<>();
    private final ArrayList<SoftPar.PhysicalLine> markedLines = new ArrayList<>();

    /**
     * Single highlight result — the CharBox under the mouse. Cleared before each processMouseInput traversal.
     */
    protected TextRun.CharBox mouseHitCharBox;

    protected RenderContext rc;

    // if false, do not show the caret
    protected boolean hasFocusInPrinciple;

    /**
     * The SoftPar that currently has the caret. Set by onFocusReceived propagation.
     */
    protected SoftPar focusedSoftPar;

    /**
     * Caret blink state — toggled by the editor's blink timer.
     */
    protected boolean caretVisible = true;

    /**
     * Caret line thickness in pixels.
     */
    protected int caretThickness = 3;

    // Performance tracking
    private long totalCalcMinWidthNanos;
    private int calcMinWidthCount;
    private long totalDoCalcDimensionsNanos;
    private int doCalcDimensionsCount;
    private long totalRenderNanos;
    private int renderCount;

    public record DocumentPerfStats(
            long calcMinWidthNanos, int calcMinWidthCount,
            long doCalcDimensionsNanos, int doCalcDimensionsCount,
            long renderNanos, int renderCount
    ) {
        public double calcMinWidthAvgMs() {
            return calcMinWidthCount > 0 ? (calcMinWidthNanos / 1_000_000.0) / calcMinWidthCount : 0;
        }

        public double doCalcDimensionsAvgMs() {
            return doCalcDimensionsCount > 0 ? (doCalcDimensionsNanos / 1_000_000.0) / doCalcDimensionsCount : 0;
        }

        public double renderAvgMs() {
            return renderCount > 0 ? (renderNanos / 1_000_000.0) / renderCount : 0;
        }
    }

    // ── Content change tracking ──────────────────────────────────────

    private Runnable onContentChanged;
    private boolean contentChanged = false;

    public void setOnContentChanged(Runnable listener) {
        this.onContentChanged = listener;
    }

    /**
     * Called by low-level methods when content is modified.
     * Future: undo stack entry point.
     */
    public void markContentChanged() {
        contentChanged = true;
    }

    /**
     * Called at entry points after processing user input.
     * Fires callback if content was changed, then clears flag.
     */
    public void checkAndFireContentChanged() {
        if (contentChanged) {
            contentChanged = false;
            fireContentChanged();
        }
    }

    public void fireContentChanged() {
        if (onContentChanged != null) {
            onContentChanged.run();
        }
    }

    // ─────────────────────────────────────────────────────────────────

    public Document(IDrawingSurface drawingSurface) {
        super(null);
        this.drawingSurface = drawingSurface;

        //this.textStyle;

        this.borderTitleFontRef = drawingSurface.getOrCreateFontRef("Segoe UI", 10);
        this.wordWrapEnabled = true;

        this.cascadingTextStyle = new CascadingTextStyle();
        pullParentTextStyle();

        indents.top = 10;
        indents.left = 10;
        indents.right = 10;
        indents.bottom = 10;
    }

    public void drawBlockBorder() {

        IDrawingSurface canvas = this.getDocument().getDrawingSurface();

        int x = renderOuterArea.left;
        int y = renderOuterArea.top;
        int w = renderOuterArea.getWidth();
        int h = renderOuterArea.getHeight();

        //String label = this.getClass().getSimpleName() + "  #" + getId() + " " + outerArea + " " + clientArea;

        String label = this.getClass().getSimpleName() + "  #" + getId();

        //int labelHeight = getDocument().getDrawingSurface().getOrCreateFontRef(this.getLogicalFontData()).getCellHeight();
        int labelHeight = getDocument().getBorderTitleFontRef().getCellHeight();

        // Light gray border (draw 4 lines)
        //int borderColor = GDI32.RGB(200, 200, 200);
        int borderColor = GDI32.RGB(0, 0, 255);
        int thickness = 1;

        if (hasFocusInPrinciple) {
            borderColor = GDI32.RGB(100, 0, 0);
            thickness = 2;
        }

        canvas.drawRect(x + thickness - 1, y + thickness - 1, w - thickness, h - thickness, thickness, borderColor);

        // Title bar: full width, light yellow background
        if (label != null && !label.isEmpty()) {
            int titleBarColor = GDI32.RGB(255, 255, 224);  // Light yellow
            // Fill full width of block, height = labelHeight (inside border)
            canvas.fillRect(x + thickness, y + thickness, w - thickness - 2, labelHeight - 10, titleBarColor);

            // Label text (left-aligned in title bar)
            canvas.drawText(x + 4, y + 2, label, GDI32.RGB(100, 100, 100), getDocument().borderTitleFontRef);

        }
    }

    public void highlightMouseCharBox(TextRun.CharBox charBox) {
        TextRun textRun = charBox.getTextRun();
        SoftPar softPar = (SoftPar) textRun.parent;
        softPar.highlightMouseCharBox(charBox);
    }

    public void init() {
        new TextRun(new SoftPar(new HardPar(this)));
    }

    public void parseHtml(String html) {
/*
        org.jsoup.nodes.Document doc = Jsoup.parse(html);
        Element body = doc.body();

        for (Element child : body.children()) {
            parseBlockElement(child, fontStyle);
        }
*/
    }

    protected void parseBlockElement(Element el, FontStyle fontData) {
        switch (el.tagName()) {
            case "p" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                HardPar hardPar = new HardPar(this);
                hardPar.parse(el, fontData);
            }
            case "blockquote" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                var block = new Blockquote(this);
                block.parse(el, fontData);
            }
            case "h1" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                Heading heading = new Heading(this);
                heading.parse(el, fontData);
            }
            case "ul" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                BulletedList unorderedList = new BulletedList(this);
                unorderedList.parse(el, fontData);
            }
            default -> {
                String text = el.text();
                if (!text.isEmpty()) {
                    HardPar.createWithText(this, text, fontData);
                }
            }
        }
    }

    @Override
    public String generateId() {
        return dsmlIdGenerator.generate();
    }

    @Override
    public Document getDocument() {
        return this;
    }

    public String toHtml() {
        return toHtml(1);  // default indent = 1 space
    }

    public String toHtml(int indentSize) {
        StringBuilder sb = new StringBuilder();
        sb.append("<html>\n");
        sb.append("<head><title>Document</title></head>\n");
        sb.append("<body>\n");
        for (TextBlock child : getChildren()) {
            child.toHtml(sb, 1, indentSize);
        }
        sb.append("</body>\n</html>");
        return sb.toString();
    }

    public void loadFromFile(Path path) throws IOException {
        String html = Files.readString(path);
        parseHtml(html);
    }

    public void saveToFile(Path path) throws IOException {
        saveToFile(path, 1);
    }

    public void saveToFile(Path path, int indentSize) throws IOException {
        Files.writeString(path, toHtml(indentSize));
    }

    public void parseMarkdown(String markdown) {
        MD_Parser.parse(markdown, this);
    }

    public void loadFromMarkdownFile(Path path) throws IOException {
        MD_Parser.parseFile(path, this);
    }

    @Override
    public void processMouseInput(MouseInputData inputData) {
        mouseHitCharBox = null;
        super.processMouseInput(inputData);
    }

    @Override
    public TextBlock onFocusReceived() {
        TextBlock focused = super.onFocusReceived();
        if (focused instanceof SoftPar sp) {
            focusedSoftPar = sp;
        }
        return focused;
    }

    public boolean handleKeyEvent(Event event) {
        boolean ctrl = (event.stateMask & SWT.CTRL) != 0;
        if (ctrl && event.keyCode == SWT.HOME) {
            handleCtrlHome(event);
            return false;
        }
        if (ctrl && event.keyCode == SWT.END) {
            handleCtrlEnd(event);
            return false;
        }

        if (focusedSoftPar != null) {

            this.handleKeyEvent(focusedSoftPar.getAncestorChain().first, event);

            checkAndFireContentChanged();
            return true;
            //return focusedSoftPar.handleKeyEvent(event);
        }
        return false;
    }

    private void handleCtrlHome(Event event) {
        boolean shift = (event.stateMask & SWT.SHIFT) != 0;
        //TextRun.CharBox anchor = shift ? selectionAnchor : null;

        if (!shift) {
            clearSelection();
        }

        onFocusReceived();

        if (shift && focusedSoftPar != null) {
            updateSelection();
        }
    }

    private void handleCtrlEnd(Event event) {
        boolean shift = (event.stateMask & SWT.SHIFT) != 0;
        //TextRun.CharBox anchor = shift ? getSelectionAnchor() : null;

        if (!shift) {
            clearSelection();
        }

        onFocusReceivedFromDown(-1);

        if (shift && focusedSoftPar != null) {
            updateSelection();
        }
    }

    public SoftPar getFocusedSoftPar() {
        return focusedSoftPar;
    }

    public int getBorderLineThickness() {
        return 1;
    }

    public int getLeftBorderMargin() {
        return 30;
    }

    public int getRightBorderMargin() {
        return 30;
    }

    public int getBottomBorderMargin() {
        return 2;
    }

    public int getBorderTitleHeight() {
        return this.borderTitleFontRef.getCellHeight() + 4;
    }


    public RenderContext calcDimensions() {

        int availableWidth = drawingSurface.getPhysicalWidth();
        int h = drawingSurface.getPhysicalHeight();

/*
        rc = new RenderContext();
        rc.width = w;
        rc.height = h;
        rc.y = 0;
*/

        //rc.charGrid = new CharGrid();

        try {
            long start = System.nanoTime();

            calcMinWidth();

            totalCalcMinWidthNanos += System.nanoTime() - start;
            calcMinWidthCount++;

            if (availableWidth < minWidth) {
                availableWidth = minWidth;
            }

/*
            if (rc.width < minWidth) {
                rc.width = minWidth;
            }
*/

            start = System.nanoTime();

            outerArea.left = 0;
            outerArea.setWidth(availableWidth);
            outerArea.top = 0;

            doCalcDimensions();

            totalDoCalcDimensionsNanos += System.nanoTime() - start;
            doCalcDimensionsCount++;
        } catch (Exception e) {
            log.error("Cannot calc dimensions", e);
        }

        return rc;
    }

    @Override
    public boolean renderClientArea() {
        return super.renderClientArea();
        //drawingSurface.drawRect();
    }

    public boolean render() {

        super.render();

        if (caretVisible && focusedSoftPar != null) {
            focusedSoftPar.drawCaret(rc);
        }

        return true;
/*
        if (rc == null) {
            return;
        }

        long start = System.nanoTime();
        try {
            rc.x = -drawingSurface.getScrollX();

            // Account for Document's border at top
            int docBorderHeight = 0;
            if (showBorder) {
                docBorderHeight = getBorderLineThickness() + getBorderTitleHeight();
            }

            // Find first visible block (accounting for document border)
            int y = docBorderHeight;
            int startIndex = 0;
            List<BlockWithOwnHeight> childList = getChildren();

            for (int i = 0; i < childList.size(); i++) {
                int h = childList.get(i).outerArea.getHeight();
                if (y + h > drawingSurface.getScrollY()) {
                    startIndex = i;
                    break;
                }
                y += h;
            }

            // Create render context
            //RenderContext rc = new RenderContext();
            //rc.width = getDocument().getDrawingSurface().getPhysicalWidth();
            //rc.height = drawingSurface.getPhysicalHeight();

            // Draw Document's border and apply margins
            if (showBorder) {
                rc.y = -drawingSurface.getScrollY();
                drawBlockBorder();
                rc.pushLeft(getBorderLineThickness() + getLeftBorderMargin());
                rc.pushRight(getBorderLineThickness() + getRightBorderMargin());
            }

            // Set y for first visible child
            rc.y = y - drawingSurface.getScrollY();

            // Render from first visible block, stop when below viewport
            for (int i = startIndex; i < childList.size(); i++) {
                childList.get(i).render();
                if (rc.y > drawingSurface.getPhysicalHeight()) {
                    break;
                }
            }

            if (showBorder) {
                rc.leftIndent.pop();
                rc.rightIndent.pop();
            }

            if (caretVisible) {
                rc.y = y - drawingSurface.getScrollY();
                //focusedSoftPar.drawCaret(rc);
            }

        } catch (Exception e) {
            log.error("Cannot render", e);
        } finally {
            totalRenderNanos += System.nanoTime() - start;
            renderCount++;
        }
*/
    }

    public IFontRef getBorderTitleFontRef() {
        return borderTitleFontRef;
    }

    public IDrawingSurface getDrawingSurface() {
        return drawingSurface;
    }

    /**
     * Get accumulated performance stats and reset counters.
     */
    public DocumentPerfStats getPerfStats() {
        DocumentPerfStats stats = new DocumentPerfStats(
                totalCalcMinWidthNanos, calcMinWidthCount,
                totalDoCalcDimensionsNanos, doCalcDimensionsCount,
                totalRenderNanos, renderCount
        );
        totalCalcMinWidthNanos = 0;
        calcMinWidthCount = 0;
        totalDoCalcDimensionsNanos = 0;
        doCalcDimensionsCount = 0;
        totalRenderNanos = 0;
        renderCount = 0;
        return stats;
    }


    public TextBlockFromDocumentPoint screenPointToCharBox(int screenPointX, int screenPointY) {
        int docX = screenPointX + drawingSurface.getScrollX();
        int docY = screenPointY + drawingSurface.getScrollY();
        return pointToCharBox(docX, docY);
    }

    @Override
    public TextBlockFromDocumentPoint pointToCharBox(int docX, int docY) {
        return super.pointToCharBox(docX, docY);
    }

    public void moveCaretToNearestCharBox(int docX, int docY) {
        TextBlockFromDocumentPoint hit = pointToNearestCharBox(docX, docY);
        if (hit != null && hit.charBox() != null) {
            SoftPar targetSp = (SoftPar) hit.textBlock();
            targetSp.caretBox = hit.charBox();
            document.focusedSoftPar = targetSp;
        }
    }


    public TextBlockFromDocumentPoint pointToNearestCharBox(int docX, int docY) {
        return searchForNearestCharBoxByDocPoint(docX, docY);
    }

    // ── Selection ──────────────────────────────────────────────────

/*
    public TextRun.CharBox getSelectionAnchor() {
        if (selectionStart == null) {
            return focusedSoftPar.caretBox;
        }
        TextRun.CharBox caret = focusedSoftPar.caretBox;
        return (caret == selectionEnd) ? selectionStart : selectionEnd;
    }
*/

    public void updateSelection() {

        if (focusedSoftPar == null) {
            return;
        }

        if (selectionAnchor == null) {
            return;
        }

        TextRun.CharBox caret = focusedSoftPar.caretBox;

        if (selectionAnchor == caret) {
            clearSelection();
            return;
        }

        SoftPar anchorSp = (SoftPar) selectionAnchor.getTextRun().parent;
        SoftPar caretSp = (SoftPar) caret.getTextRun().parent;

        boolean anchorFirst;
        if (anchorSp == caretSp) {
            anchorFirst = anchorSp.isCharBoxBefore(selectionAnchor, caret);
        } else {
            BlockPairChains chains = new BlockPairChains(anchorSp, caretSp, this);
            StructuralBlock commonAncestor = (StructuralBlock) chains.getCommonAncestor();
            anchorFirst = commonAncestor.isABeforeB(chains);
        }

        if (anchorFirst) {
            selectionStart = selectionAnchor;
            selectionEnd = caret.prev;
        } else {
            selectionStart = caret;
            selectionEnd = selectionAnchor.prev;
        }

        markSelection();
    }

    public void clearSelection() {
        clearSelectionMarks();
        selectionAnchor = null;
        selectionStart = null;
        selectionEnd = null;
    }

    private void clearSelectionMarks() {
        for (int i = 0; i < markedBlocks.size(); i++) {
            BlockWithOwnHeight block = markedBlocks.get(i);
            block.inSelection = false;
            block.containsSelectionStart = false;
            block.containsSelectionEnd = false;
        }
        //for (int i = 0; i < markedLines.size(); i++) {
        //    markedLines.get(i).inSelection = false;
        //}
        markedBlocks.clear();
        markedLines.clear();
    }

    private void markSelection() {
/*
        clearSelectionMarks();

        if (selectionStart == null || selectionEnd == null) {
            return;
        }

        SoftPar startSp = (SoftPar) selectionStart.getTextRun().parent;
        SoftPar endSp = (SoftPar) selectionEnd.getTextRun().parent;

        // Mark containsSelectionStart on the chain from startSp up to Document
        markChainContainsSelectionStart(startSp);

        // Mark containsSelectionEnd on the chain from endSp up to Document
        markChainContainsSelectionEnd(endSp);

        if (startSp == endSp) {
            markLinesInSameSoftPar(startSp);
            return;
        }

        // Cross-block selection
        BlockPairChains chains = new BlockPairChains(startSp, endSp, this);
        StructuralBlock ancestor = (StructuralBlock) chains.getCommonAncestor();

        // Middle: children of common ancestor between the two tails — fully in selection
        int indexA = ancestor.findChildIndex((BlockWithOwnHeight) chains.getTailA(0));
        int indexB = ancestor.findChildIndex((BlockWithOwnHeight) chains.getTailB(0));
        for (int i = indexA + 1; i < indexB; i++) {
            markSubtreeInSelection(ancestor.getChildren().get(i));
        }

        // Start tail: at each StructuralBlock level, children AFTER the path element
        for (int depth = 0; depth < chains.getTailASize() - 1; depth++) {
            TextBlock tailBlock = chains.getTailA(depth);
            if (tailBlock instanceof StructuralBlock sb) {
                int childIndex = sb.findChildIndex((BlockWithOwnHeight) chains.getTailA(depth + 1));
                for (int i = childIndex + 1; i < sb.getChildren().size(); i++) {
                    markSubtreeInSelection(sb.getChildren().get(i));
                }
            }
        }

        // End tail: at each StructuralBlock level, children BEFORE the path element
        for (int depth = 0; depth < chains.getTailBSize() - 1; depth++) {
            TextBlock tailBlock = chains.getTailB(depth);
            if (tailBlock instanceof StructuralBlock sb) {
                int childIndex = sb.findChildIndex((BlockWithOwnHeight) chains.getTailB(depth + 1));
                for (int i = 0; i < childIndex; i++) {
                    markSubtreeInSelection(sb.getChildren().get(i));
                }
            }
        }

        // Physical lines in boundary SoftPars
        markLinesAfterStart(startSp);
        markLinesBeforeEnd(endSp);
*/
    }

    private void markChainContainsSelectionStart(BlockWithOwnHeight block) {
        TextBlock current = block;
        while (current != this) {
            if (current instanceof BlockWithOwnHeight bwoh) {
                bwoh.containsSelectionStart = true;
                markedBlocks.add(bwoh);
            }
            current = current.parent;
        }
    }

    private void markChainContainsSelectionEnd(BlockWithOwnHeight block) {
        TextBlock current = block;
        while (current != this) {
            if (current instanceof BlockWithOwnHeight bwoh) {
                bwoh.containsSelectionEnd = true;
                markedBlocks.add(bwoh);
            }
            current = current.parent;
        }
    }

    private void markSubtreeInSelection(BlockWithOwnHeight block) {
        block.inSelection = true;
        markedBlocks.add(block);
        if (block instanceof StructuralBlock sb) {
            for (BlockWithOwnHeight child : sb.getChildren()) {
                markSubtreeInSelection(child);
            }
        }
    }

    private void markLinesInSameSoftPar(SoftPar sp) {
/*
        int startLineIndex = selectionStart.physicalLine.index;
        int endLineIndex = selectionEnd.physicalLine.index;

        if (startLineIndex == endLineIndex) {
            return;
        }

        for (int i = startLineIndex + 1; i <= endLineIndex; i++) {
            SoftPar.PhysicalLine line = sp.physicalLines.get(i);
            line.inSelection = true;
            markedLines.add(line);
        }
*/
    }

    private void markLinesAfterStart(SoftPar sp) {
/*
        int startLineIndex = selectionStart.physicalLine.index;
        for (int i = startLineIndex + 1; i < sp.physicalLines.size(); i++) {
            SoftPar.PhysicalLine line = sp.physicalLines.get(i);
            line.inSelection = true;
            markedLines.add(line);
        }
*/
    }

    private void markLinesBeforeEnd(SoftPar sp) {
/*
        int endLineIndex = selectionEnd.physicalLine.index;
        for (int i = 0; i <= endLineIndex; i++) {
            SoftPar.PhysicalLine line = sp.physicalLines.get(i);
            line.inSelection = true;
            markedLines.add(line);
        }
*/
    }

    public void selectRange(TextRun.CharBox start, TextRun.CharBox end) {
        selectionStart = start;
        selectionEnd = end;
        markSelection();
    }

    // ── Style toggle ──────────────────────────────────────────────────

    public boolean toggleStyleOnSelection(CTS_Field_Enum field) {
        if (selectionStart == null || selectionEnd == null) {
            return false;
        }

        SoftPar startSp = selectionStart.getTextRun().getParent();
        SoftPar endSp = selectionEnd.getTextRun().getParent();
        if (startSp != endSp) {
            return false;  // multi-SoftPar not supported yet
        }

        boolean isCaretBoxAtSelStart = focusedSoftPar.caretBox == selectionStart;

        SoftPar.StyleToggleResult result = startSp.toggleBooleanStyle(field, selectionStart, selectionEnd);
        selectionStart = result.newSelStart();
        selectionEnd = result.newSelEnd();

        if (isCaretBoxAtSelStart) {
            focusedSoftPar.caretBox = selectionStart;
        } else {
            focusedSoftPar.caretBox = selectionEnd.next;
        }

        calcDimensions();

        markSelection();

        checkAndFireContentChanged();
        return true;
    }

    // ── Copy ───────────────────────────────────────────────────────

    public String getSelectedText() {
        if (selectionStart == null || selectionEnd == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        getSelectionPlainText(sb);
        return sb.toString();
    }

    public ArrayList<TextBlock> getAncestorChain(TextBlock a) {
        ArrayList<TextBlock> parentChain = new ArrayList<>();
        TextBlock parent = a.parent;
        while (parent != document) {
            parentChain.add(parent);
            parent = parent.parent;
        }
        return parentChain;
    }

    public BlockWithOwnHeight findCommonAncestor(TextBlock a, TextBlock b) {

        ArrayList<TextBlock> chainA = getAncestorChain(a);
        ArrayList<TextBlock> chainB = getAncestorChain(b);

        int i = chainA.size() - 1;
        int j = chainB.size() - 1;

        BlockWithOwnHeight commonAncestor = this;
        while (i >= 0 && j >= 0 && chainA.get(i) == chainB.get(j)) {
            commonAncestor = (BlockWithOwnHeight) chainA.get(i);
            i--;
            j--;
        }
        return commonAncestor;
    }

    public boolean isShowTextRuns() {
        return showTextRuns;
    }

    public void setShowTextRuns(boolean showTextRuns) {
        this.showTextRuns = showTextRuns;
    }

    public void setFocusedSoftPar(SoftPar focusedSoftPar) {
        this.focusedSoftPar = focusedSoftPar;
    }
}
