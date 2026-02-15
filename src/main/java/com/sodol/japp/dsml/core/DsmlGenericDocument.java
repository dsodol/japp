package com.sodol.japp.dsml.core;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.dsml.core.cascading_text_style.CTS_Field_Enum;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;
import com.sodol.japp.dsml.dsml_md.Blockquote;
import com.sodol.japp.dsml.dsml_md.BulletedList;
import com.sodol.japp.dsml.dsml_md.MdHeading;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

import com.sodol.japp.ui.FontStyle;
import com.sodol.japp.dsml.core.undo.BlockPath;
import com.sodol.japp.dsml.core.undo.CaretPosition;
import com.sodol.japp.dsml.core.undo.ContentUndoEntry;
import com.sodol.japp.dsml.core.undo.SelectionState;
import com.sodol.japp.dsml.core.undo.UndoStack;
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
import java.util.Map;

/*
    DSML (DS Markup Language) document - generic base for a family of DSML documents.
    Since it's purpose is to serve as model for the editor, the data and
    presentation are closely coupled by design.

*/

public class DsmlGenericDocument extends StructuredSemanticBlock {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final DsmlIdGenerator dsmlIdGenerator = new DsmlIdGenerator();
    protected final UndoStack undoStack = new UndoStack(this);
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
    //protected TextRun.CharBox selectionStart;
    //protected TextRun.CharBox selectionEnd;

    protected CharBoxRange selectionRange;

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

    private boolean contentChanged = false;
    private ContentUndoEntry pendingUndoEntry = null;

    /**
     * Captures a snapshot before a potential mutation. Call at method start.
     * The snapshot is held pending until commitContentChanged() is called.
     * If no mutation occurs, the pending snapshot is simply discarded.
     *
     * @param affectedBlock the smallest subtree that may be modified
     */
    public void prepareSnapshot(TextBlock affectedBlock) {
        // Skip if affected block is the Document itself (can't undo root-level changes)
        if (affectedBlock == this) {
            return;
        }

        // 1. Build path to affected block
        BlockPath path = BlockPath.of(affectedBlock);

        // 2. Capture caret position
        CaretPosition caretPos = CaretPosition.capture(this, affectedBlock);

        // 3. Capture selection state
        SelectionState selState = SelectionState.capture(this, affectedBlock);

        // 4. Serialize block to HTML
        StringBuilder sb = new StringBuilder();
        affectedBlock.toHtml(new ToHtmlContext(sb, 0, 1));
        String htmlSnapshot = sb.toString();

        // 5. Store as pending (will be pushed by commitContentChanged)
        pendingUndoEntry = new ContentUndoEntry(path, htmlSnapshot, caretPos, selState);
    }

    /**
     * Commits a pending snapshot to the undo stack (if any) and marks content as changed.
     * Call this after mutation actually occurs.
     */
    public void commitContentChanged() {
        if (pendingUndoEntry != null) {
            undoStack.push(pendingUndoEntry);
            pendingUndoEntry = null;
        }
        contentChanged = true;
    }

    /**
     * Discards any pending snapshot. Called when structural operations
     * supersede content changes.
     */
    public void discardPendingSnapshot() {
        pendingUndoEntry = null;
    }

    /**
     * Convenience method: prepares snapshot and immediately commits.
     * Use when mutation is certain to occur.
     *
     * @param affectedBlock the smallest subtree that will be modified, or null to just set the flag
     */
    public void markContentChanged(TextBlock affectedBlock) {
        if (affectedBlock == null) {
            // Just set flag (used by undo to signal change without creating entry)
            contentChanged = true;
            return;
        }
        prepareSnapshot(affectedBlock);
        commitContentChanged();
    }

    /**
     * Returns true if content has been modified since last calcDimensions().
     */
    public boolean isContentChanged() {
        return contentChanged;
    }

    /**
     * Sets the contentChanged flag directly. Used by structural operations
     * that manage their own undo entries.
     */
    public void setContentChanged(boolean changed) {
        this.contentChanged = changed;
    }

    /**
     * Clears contentChanged flag without recalculating.
     * Call after document loading/initialization to prevent
     * false dirty state on first key event.
     */
    public void clearContentChangedFlag() {
        contentChanged = false;
    }

    // ── Undo ──────────────────────────────────────────────────────────

    /**
     * Returns true if there are undo entries.
     */
    public boolean canUndo() {
        return undoStack.canUndo();
    }

    /**
     * Performs undo, restoring the previous state.
     */
    public void undo() {
        undoStack.undo();
    }

    /**
     * Returns the undo stack (for advanced usage).
     */
    public UndoStack getUndoStack() {
        return undoStack;
    }

    /**
     * Returns true if the document has unsaved changes.
     */
    public boolean isDirty() {
        return undoStack.isDirty();
    }

    /**
     * Marks the current state as saved. Call after successful save.
     */
    public void markSaved() {
        undoStack.markSaved();
    }

    // ─────────────────────────────────────────────────────────────────

    public DsmlGenericDocument(IDrawingSurface drawingSurface) {
        super(null, null);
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
        HardPar hp = new HardPar(this, null);
        add(hp);
        SoftPar sp = new SoftPar(hp, null);
        hp.add(sp);
        TextRun tr = new TextRun(sp, null);
        sp.addTextRun(tr);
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
                HardPar hardPar = new HardPar(this, null);
                add(hardPar);
                hardPar.parse(el, fontData);
            }
            case "blockquote" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                var block = new Blockquote(this, null);
                add(block);
                block.parse(el, fontData);
            }
            case "h1" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                MdHeading heading = new MdHeading(this, null, 1);
                add(heading);
                heading.parse(el, fontData);
            }
            case "ul" -> {
                HtmlWhitespaceNormalizer.normalizeBlock(el);
                BulletedList unorderedList = new BulletedList(this, null);
                add(unorderedList);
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

    public DsmlIdGenerator getDsmlIdGenerator() {
        return dsmlIdGenerator;
    }

    @Override
    public DsmlGenericDocument getDocument() {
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
        ToHtmlContext ctx = new ToHtmlContext(sb, 1, indentSize);
        for (TextBlock child : getChildren()) {
            child.toHtml(ctx);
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

    public void handleKeyEvent(Event event) {
        boolean ctrl = (event.stateMask & SWT.CTRL) != 0;

        if (ctrl && event.keyCode == 'z') {
            if (canUndo()) {
                undo();
            }
            return;
        }

        if (ctrl && event.keyCode == 'b') {
            toggleStyleOnSelection(CTS_Field_Enum.BOLD);
            return;
        }

        if (ctrl && event.keyCode == 'i') {
            toggleStyleOnSelection(CTS_Field_Enum.ITALIC);
            return;
        }

        if (ctrl && event.keyCode == SWT.HOME) {
            handleCtrlHome(event);
            return;
        }
        if (ctrl && event.keyCode == SWT.END) {
            handleCtrlEnd(event);
            return;
        }

        if (focusedSoftPar != null) {
            this.handleKeyEvent(focusedSoftPar.getAncestorChain().first, event);
        }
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

        contentChanged = false;
        return rc;
    }

    @Override
    public boolean renderClientArea() {
        return super.renderClientArea();
        //drawingSurface.drawRect();
    }

    public boolean render() {

        super.render();

        drawBlockBorder();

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

        //log.trace("selectionAnchor: {}", selectionAnchor);

        if (focusedSoftPar == null) {
            return;
        }

        if (selectionAnchor == null) {
            return;
        }

        TextRun.CharBox caret = focusedSoftPar.caretBox;

        if (selectionRange != null && !selectionRange.isSame(selectionAnchor, caret)) {
            selectionRange.markSelectionForBlocksInBetween(false);
            selectionRange = null;
        }

        if (selectionRange == null && (selectionAnchor != caret)) {
            selectionRange = new CharBoxRange(selectionAnchor, caret);
        }

        //log.trace("{}", document.selectionRange);
        if (selectionRange != null) {
            selectionRange.markSelectionForBlocksInBetween(true);
        }
    }

    public void clearSelection() {

        if (document.selectionRange != null) {
            document.selectionRange.markSelectionForBlocksInBetween(false);
        }

        selectionAnchor = null;
        document.selectionRange = null;
    }

    // ── Mouse input (headless-testable) ───────────────────────────────

    /**
     * Handle click at document coordinates.
     * Clears selection, places caret, sets anchor for potential drag.
     */
    public void onClickAt(int docX, int docY) {
        clearSelection();
        moveCaretToNearestCharBox(docX, docY);
        if (focusedSoftPar != null) {
            selectionAnchor = focusedSoftPar.caretBox;
        }
    }

    /**
     * Handle drag to document coordinates.
     * Extends selection from anchor to current position.
     */
    public void onDragTo(int docX, int docY) {
        moveCaretToNearestCharBox(docX, docY);
        updateSelection();
    }

    /**
     * Handle double-click at document coordinates.
     * Selects the word at the click position.
     */
    public void onDoubleClickAt(int docX, int docY) {
        if (focusedSoftPar == null) return;

        SoftPar sp = focusedSoftPar;
        TextRun.CharBox caret = sp.caretBox;
        if (caret == null) return;

        SoftPar.UnbreakableSegment word = sp.findWordAt(caret);
        if (word == null) return;

        // Segment may start with a space (segments after the first). Skip it.
        TextRun.CharBox start = word.firstCharBox();
        if (start.ch == ' ') start = start.next;

        TextRun.CharBox end = word.lastCharBox().next;
        sp.caretBox = end;

        selectionAnchor = start;
        updateSelection();
    }

    // ── Style toggle ──────────────────────────────────────────────────

    public boolean toggleStyleOnSelection(CTS_Field_Enum field) {
        if (selectionRange == null || selectionRange.isEmpty()) {
            return false;
        }

        boolean isCaretBoxAtStart = focusedSoftPar.caretBox == selectionRange.start;
        selectionAnchor = selectionRange.buildTextRuns(selectionAnchor);
        if (isCaretBoxAtStart) {
            focusedSoftPar.caretBox = selectionRange.start;
        } else {
            focusedSoftPar.caretBox = selectionRange.nextAfterEnd;
        }

        boolean apply = selectionRange.shouldApplyStyle(field);
        selectionRange.applyStyle(field, apply);

        commitContentChanged();  // Commit snapshot prepared by buildTextRuns
        return true;
    }

    // ── Copy ───────────────────────────────────────────────────────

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

    public boolean isShowEols() {
        return showEols;
    }

    public void setShowEols(boolean showEols) {
        this.showEols = showEols;
    }

    public void setFocusedSoftPar(SoftPar focusedSoftPar) {
        this.focusedSoftPar = focusedSoftPar;
    }

    public TextRun.CharBox getSelectionAnchor() {
        return selectionAnchor;
    }

    public void setSelectionAnchor(TextRun.CharBox anchor) {
        this.selectionAnchor = anchor;
    }

    @Override
    public boolean checkIntegrity(VerificationContext ctx) {
        try {
            boolean ok = super.checkIntegrity(ctx);

            if (focusedSoftPar != null && !ctx.focusedSoftParFound) {
                log.error("checkIntegrity: focusedSoftPar is set but was not found in the tree");
                ok = false;
            }

            return ok;
        } catch (Exception e) {
            log.error("checkIntegrity: exception during tree walk", e);
            return false;
        }
    }

    /*

        The goal of this method is to create the smallest possible valid document containing
        the range (typically - the selection range), kind of "range envelope".

        Since DSML by design is polymorphic, the definition of "valid document" varies.

        Essentially, the resulting structure depends on semantics.

        Quite possibly the range simply cannot exist on itself (e.g. SoftPar requires HardPar envelope etc.).

     */

    @Override
    protected String getHtmlTag() {
        return "body";
    }

    @Override
    protected void generateHtmlOpenTag(ToHtmlContext ctx) {
        ctx.line("<html>");
        super.generateHtmlOpenTag(ctx);
    }

    @Override
    protected void generateHtmlCloseTag(ToHtmlContext ctx) {
        super.generateHtmlCloseTag(ctx);
        ctx.line("</html>");
    }

    @Override
    public Map<String, String> getAttributes(ToHtmlContext ctx) {
        Map<String, String> result = super.getAttributes(ctx);

        if (ctx instanceof CopyToHtmlContext ctx2) {
            result.put("data-range-start", ctx2.range.start.getSoftPar().getId());
            result.put("data-range-end", ctx2.range.end.getSoftPar().getId());
        }

        return result;
    }

    @Override
    public void copyRangeToHtml(CopyToHtmlContext ctx) {
        super.copyRangeToHtml(ctx);
    }

    @Override
    public void paste(PasteContext ctx) {
        if (ctx.range.commonAncestor instanceof SoftPar srcSoftPar && ctx.pasteTarget instanceof SoftPar) {
            ctx.pasteTarget.pasteAsCommonAncestor(ctx);
        }
    }

    @Override
    public boolean pullParentTextStyle() {
        return super.pullParentTextStyle();
    }

    @Override
    public void pullParentTextStyleForced() {
        this.textStyle = null;
        super.pullParentTextStyleForced();
    }

    // joins content of the softPar into prevSoftPar and deletes the softPar
    public TextRun.CharBox joinSoftPars(SoftPar prevSoftPar, SoftPar softPar) {
        TextRun run = softPar.textRuns.first;

        TextRun.CharBox newCaretBox = null;

        // the last is EOL, no need to copy that
        while (run != softPar.textRuns.last) {
            TextRun newTextRun = run.copyTo(prevSoftPar);
            prevSoftPar.addTextRun(newTextRun);
            if (newCaretBox == null) {
                newCaretBox = newTextRun.charBoxes.first;
            }
            run = run.next;
        }

        StructuralBlock parent = (StructuralBlock) softPar.getParent();
        parent.removeChild(softPar, true);

        if (newCaretBox == null) {
            newCaretBox = prevSoftPar.lastCharBox;
        }

        document.markContentChanged(null);

        return newCaretBox;
    }

    public boolean deleteSelection() {
        if (selectionRange != null && !selectionRange.isEmpty()) {
            selectionRange.deleteSelection();
            return true;
        }
        return false;
    }
}
