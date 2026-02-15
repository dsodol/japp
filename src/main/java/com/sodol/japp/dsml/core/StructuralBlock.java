package com.sodol.japp.dsml.core;

import com.sodol.japp.dsml.core.undo.AddUndoEntry;
import com.sodol.japp.dsml.core.undo.BlockPath;
import com.sodol.japp.dsml.core.undo.CaretPosition;
import com.sodol.japp.dsml.core.undo.RemoveUndoEntry;
import com.sodol.japp.dsml.core.undo.SelectionState;
import com.sodol.japp.dsml.dsml_md.HorizontalRule;
import com.sodol.japp.dsml.extended.Heading;
import com.sodol.japp.ui.Colors;
import com.sodol.japp.ui.IDrawingSurface;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;

public class StructuralBlock extends BlockWithOwnHeight {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final List<BlockWithOwnHeight> children = new ArrayList<>();

    protected int insertionBarHeight;

    public StructuralBlock(StructuralBlock parent, String id) {
        super(parent, id);
    }

    public List<BlockWithOwnHeight> getChildren() {
        return children;
    }

    public BlockWithOwnHeight add(BlockWithOwnHeight child) {
        return addInternal(child, true);
    }

    /**
     * Internal add without undo entry. Used during undo operations.
     */
    protected BlockWithOwnHeight addInternal(BlockWithOwnHeight child, boolean createUndo) {
        DsmlGenericDocument doc = getDocument();

        // Capture caret BEFORE adding (so we can restore to position before add)
        CaretPosition caret = createUndo ? CaretPosition.capture(doc, this) : null;
        SelectionState sel = createUndo ? SelectionState.capture(doc, this) : null;

        child.indexInParentsChildren = children.size();
        children.add(child);

        if (createUndo) {
            doc.discardPendingSnapshot();  // Structural op supersedes content changes
            BlockPath path = BlockPath.of(child);
            doc.getUndoStack().push(new AddUndoEntry(path, caret, sel));
            doc.setContentChanged(true);
        }
        return child;
    }

    public void insertChildAt(int index, BlockWithOwnHeight child, boolean recalcIndexInParentsChildren) {
        insertChildAtInternal(index, child, recalcIndexInParentsChildren, true);
    }

    /**
     * Internal insert without undo entry. Used during undo operations.
     */
    protected void insertChildAtInternal(int index, BlockWithOwnHeight child, boolean recalcIndexInParentsChildren, boolean createUndo) {
        DsmlGenericDocument doc = getDocument();

        // Capture caret BEFORE inserting (so we can restore to position before insert)
        CaretPosition caret = createUndo ? CaretPosition.capture(doc, this) : null;
        SelectionState sel = createUndo ? SelectionState.capture(doc, this) : null;

        children.add(index, child);
        if (recalcIndexInParentsChildren) {
            for (int i = index; i < children.size(); i++) {
                children.get(i).indexInParentsChildren = i;
            }
        }

        if (createUndo) {
            doc.discardPendingSnapshot();  // Structural op supersedes content changes
            BlockPath path = BlockPath.of(child);
            doc.getUndoStack().push(new AddUndoEntry(path, caret, sel));
            doc.setContentChanged(true);
        }
    }

    public void removeChild(BlockWithOwnHeight child, boolean recalcIndexInParentsChildren) {
        removeChildInternal(child, recalcIndexInParentsChildren, true);
    }

    /**
     * Internal remove without undo entry. Used during undo operations.
     */
    public void removeChildInternal(BlockWithOwnHeight child, boolean recalcIndexInParentsChildren, boolean createUndo) {
        DsmlGenericDocument doc = getDocument();

        if (createUndo) {
            doc.discardPendingSnapshot();  // Structural op supersedes content changes
            // Snapshot the child BEFORE removing
            BlockPath path = BlockPath.of(child);
            // Capture caret relative to parent (not the child being removed)
            CaretPosition caret = CaretPosition.capture(doc, this);
            SelectionState sel = SelectionState.capture(doc, this);
            StringBuilder sb = new StringBuilder();
            child.toHtml(new ToHtmlContext(sb, 0, 1));
            String html = sb.toString();
            doc.getUndoStack().push(new RemoveUndoEntry(path, html, caret, sel));
        }

        if (doc.focusedSoftPar != null && child.isAncestorOf(doc.focusedSoftPar)) {
            relocateFocus(child);
        }

        doc.clearSelection();
        int removedIndex = child.indexInParentsChildren;
        children.remove(child);
        if (recalcIndexInParentsChildren) {
            for (int i = removedIndex; i < children.size(); i++) {
                children.get(i).indexInParentsChildren = i;
            }
        }

        if (createUndo) {
            doc.setContentChanged(true);
        }
    }

    private void relocateFocus(BlockWithOwnHeight child) {
        DsmlGenericDocument doc = getDocument();
        int targetX = doc.focusedSoftPar.caretBox != null ? doc.focusedSoftPar.caretBox.getDocX() : 0;
        int index = findChildIndex(child);

        // Try siblings below
        for (int i = index + 1; i < children.size(); i++) {
            if (children.get(i).onFocusReceived(targetX) != null) return;
        }

        // Try siblings above
        for (int i = index - 1; i >= 0; i--) {
            if (children.get(i).onFocusReceivedFromDown(targetX) != null) return;
        }

        // Delegate to parent
        if (parent != null) {
            parent.moveCaretDown(this, targetX);
            if (doc.focusedSoftPar == null || !child.isAncestorOf(doc.focusedSoftPar)) return;

            parent.moveCaretUp(this, targetX);
            if (doc.focusedSoftPar == null || !child.isAncestorOf(doc.focusedSoftPar)) return;
        }

        // Last resort
        doc.focusedSoftPar = null;
    }

    @Override
    public void calcMinWidth() {
        pullParentTextStyle();

        int maxChildMinWidth = 0;

        for (int i = 0; i < children.size(); i++) {
            BlockWithOwnHeight child = children.get(i);
            child.indexInParentsChildren = i;

            child.calcMinWidth();

            if (child.minWidth > maxChildMinWidth) {
                maxChildMinWidth = child.minWidth;
            }

        }

        minWidth = getEffectiveLeftIndent() + getEffectiveRightIndent()
                + contentIndents.left + contentIndents.right
                + maxChildMinWidth;

    }

    @Override
    public void calcContentAreaDimensions() {

        int y = clientArea.getTop() + contentIndents.top;

        if (showBorder) {
            y += insertionBarHeight;
            clientArea.actualHeight += insertionBarHeight;
        }

        for (int i = 0; i < children.size(); i++) {
            BlockWithOwnHeight child = children.get(i);
            child.indexInParentsChildren = i;

            child.outerArea.top = y;
            child.outerArea.left = clientArea.left + contentIndents.left;
            child.outerArea.right = clientArea.right + contentIndents.right;

            child.doCalcDimensions();

            clientArea.actualHeight += child.outerArea.getHeight();

            y += child.outerArea.getHeight();

            if (showBorder) {
                y += insertionBarHeight;
                clientArea.actualHeight += insertionBarHeight;
            }

        }

        clientArea.actualHeight += contentIndents.bottom;
    }

    private void drawInsertionBar(int docY) {
        IDrawingSurface canvas = getDocument().getDrawingSurface();
        int scrollY = canvas.getScrollY();
        int barX = renderClientArea.getLeft();
        int barW = renderClientArea.getAvailableWidth();
        canvas.fillRect(barX, docY - scrollY, barW, insertionBarHeight, Colors.SALAD);
    }

    @Override
    public boolean renderClientArea() {

        if (showBorder) {
            drawInsertionBar(clientArea.getTop() + contentIndents.top);

            for (int i = 0; i < children.size(); i++) {
                BlockWithOwnHeight child = children.get(i);
                boolean shouldContinue = child.render();
                drawInsertionBar(child.outerArea.getBottom() + 1);
                if (!shouldContinue) {
                    return false;
                }
            }
            return true;
        }

        for (BlockWithOwnHeight child : children) {
            boolean shouldContinue = child.render();
            if (!shouldContinue) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void processMouseInput(MouseInputData inputData) {
/*
        if (inputData.mouseY < absoluteY || inputData.mouseY >= absoluteY + height) {
            return;
        }
        for (TextBlock child : children) {
            child.processMouseInput(inputData);
        }
*/
    }


/*
    public void moveCaretDown(TextBlock requestingChild, int targetX) {
        int index = children.indexOf(requestingChild);
        for (int i = index + 1; i < children.size(); i++) {
            SoftPar sp = children.get(i).getFirstSoftPar();
            if (sp != null) {
                document.focusedSoftPar = sp;
                sp.acceptFocusAtFirstLine(targetX);
                return;
            }
        }
        if (parent != null) {
            parent.moveCaretDown(this, targetX);
        }
    }

    public void moveCaretUp(TextBlock requestingChild, int targetX) {
        int index = children.indexOf(requestingChild);
        for (int i = index - 1; i >= 0; i--) {
            SoftPar sp = children.get(i).getLastSoftPar();
            if (sp != null) {
                document.focusedSoftPar = sp;
                sp.acceptFocusAtLastLine(targetX);
                return;
            }
        }
        if (parent != null) {
            parent.moveCaretUp(this, targetX);
        }
    }
*/

    @Override
    public TextBlock onFocusReceived() {
        for (TextBlock child : children) {
            TextBlock focused = child.onFocusReceived();
            if (focused != null) return focused;
        }
        return null;
    }

    @Override
    public TextBlock onFocusReceived(int targetX) {
        for (TextBlock child : children) {
            TextBlock focused = child.onFocusReceived(targetX);
            if (focused != null) return focused;
        }
        return null;
    }

    @Override
    public void moveCaretDown(TextBlock requestingChild, int targetX) {
        int index = findChildIndex((BlockWithOwnHeight) requestingChild);

        for (int i = index + 1; i < children.size(); i++) {
            TextBlock child = children.get(i);
            TextBlock focused = child.onFocusReceived(targetX);
            if (focused != null) return;
        }

        if (parent != null) {
            parent.moveCaretDown(this, targetX);
        }
    }

    @Override
    public void moveCaretUp(TextBlock requestingChild, int targetX) {
        int index = findChildIndex((BlockWithOwnHeight) requestingChild);

        for (int i = index - 1; i >= 0; i--) {
            TextBlock child = children.get(i);
            TextBlock focused = child.onFocusReceivedFromDown(targetX);
            if (focused != null) return;
        }

        if (parent != null) {
            parent.moveCaretUp(this, targetX);
        }
    }

    public void setShowBorder(boolean show) {
        showBorder = show;
        for (TextBlock child : children) {
            child.setShowBorder(show);
        }
    }

    @Override
    public TextBlockFromDocumentPoint pointToCharBox(int docX, int docY) {
        //log.trace("pointToCharBox: {} docX={} docY={} absoluteY={} height={}", getClass().getSimpleName(), docX, docY, outerArea.getTop(), outerArea.getHeight());
        if (docY < outerArea.top || docY > outerArea.getBottom()) {
            //log.trace("pointToCharBox: {} OUT OF BOUNDS", getClass().getSimpleName());
            return null;
        }

        BlockWithOwnHeight child = findChildAtY(docY);
        //log.trace("pointToCharBox: {} findChildAtY -> {}", getClass().getSimpleName(), child != null ? child.getClass().getSimpleName() : "null");
        if (child != null) {
            TextBlockFromDocumentPoint result = child.pointToCharBox(docX, docY);
            if (result != null) {
                return result;
            }
        }

        //log.trace("pointToCharBox: {} returning (this, null)", getClass().getSimpleName());
        return new TextBlockFromDocumentPoint(this, null);
    }

    public int findChildIndex(BlockWithOwnHeight targetChild) {
        return targetChild.indexInParentsChildren;
    }

    public BlockWithOwnHeight findChildAtY(int y) {
        int lo = 0;
        int hi = children.size() - 1;

        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            BlockWithOwnHeight child = (BlockWithOwnHeight) children.get(mid);

            if (y < child.outerArea.getTop()) {
                hi = mid - 1;
            } else if (y >= child.outerArea.getBottom()) {
                lo = mid + 1;
            } else {
                return child;
            }
        }

        return null;
    }

    /**
     * Returns the insertion index (0..children.size()) if the document-space Y
     * falls in an insertion bar gap, or -1 if it doesn't.
     * Bar 0 = before child 0, bar i = between child[i-1] and child[i],
     * bar N = after child[N-1].
     */
    protected int findInsertionBarAt(int docY) {
        if (children.isEmpty()) return -1;

        // Before first child
        int firstChildTop = children.get(0).outerArea.getTop();
        if (docY < firstChildTop && docY >= firstChildTop - insertionBarHeight) {
            return 0;
        }

        // After each child
        for (int i = 0; i < children.size(); i++) {
            int gapTop = children.get(i).outerArea.getBottom() + 1;
            if (docY >= gapTop && docY < gapTop + insertionBarHeight) {
                return i + 1;
            }
        }

        return -1;
    }

    @Override
    protected TextBlock onFocusReceivedFromDown(int targetX) {
        for (int i = children.size() - 1; i >= 0; i--) {
            TextBlock child = children.get(i);
            TextBlock focused = child.onFocusReceivedFromDown(targetX);
            if (focused != null) return focused;
        }
        return null;
    }

    // ── Nearest CharBox search ────────────────────────────────────

    @Override
    public TextBlockFromDocumentPoint searchForNearestCharBoxByDocPoint(int docX, int docY) {
        if (docY < outerArea.top || docY > outerArea.getBottom()) return null;
        if (docX < outerArea.left || docX > outerArea.getRight()) return null;

        if (children.isEmpty()) return null;

        BlockWithOwnHeight child = findChildAtY(docY);

        if (child == null) {
            // docY fell in a gap (border/indent area between children).
            // Find the insertion point: first child whose top is above docY.
            int belowIndex = children.size();
            for (int i = 0; i < children.size(); i++) {
                if (children.get(i).outerArea.getTop() > docY) {
                    belowIndex = i;
                    break;
                }
            }
            return searchSiblings(docX, docY, belowIndex - 1, belowIndex);
        }

        int hitIndex = findChildIndex(child);

        // Recurse into the hit child
        TextBlockFromDocumentPoint result = child.searchForNearestCharBoxByDocPoint(docX, docY);
        if (result != null && result.charBox() != null) {
            return result;
        }

        // Child had no CharBox — expand to siblings
        return searchSiblings(docX, docY, hitIndex - 1, hitIndex + 1);
    }

    protected TextBlockFromDocumentPoint searchSiblings(int docX, int docY, int startUp, int startDown) {
        TextBlockFromDocumentPoint upResult = null;
        TextBlockFromDocumentPoint downResult = null;

        for (int i = startUp; i >= 0; i--) {
            upResult = children.get(i).searchNearestCharBoxUp(docX, docY);
            if (upResult != null) break;
        }

        for (int i = startDown; i < children.size(); i++) {
            downResult = children.get(i).searchNearestCharBoxDown(docX, docY);
            if (downResult != null) break;
        }

        if (upResult != null && downResult != null) {
            return closer(docX, docY, upResult, downResult);
        }
        if (upResult != null) return upResult;
        if (downResult != null) return downResult;
        return null;
    }

    @Override
    public TextBlockFromDocumentPoint searchNearestCharBoxUp(int docX, int docY) {
        for (int i = children.size() - 1; i >= 0; i--) {
            TextBlockFromDocumentPoint result = children.get(i).searchNearestCharBoxUp(docX, docY);
            if (result != null) return result;
        }
        return null;
    }

    @Override
    public TextBlockFromDocumentPoint searchNearestCharBoxDown(int docX, int docY) {
        for (int i = 0; i < children.size(); i++) {
            TextBlockFromDocumentPoint result = children.get(i).searchNearestCharBoxDown(docX, docY);
            if (result != null) return result;
        }
        return null;
    }

    // ── Plain text extraction ───────────────────────────────────────

    @Override
    public void getPlainText(StringBuilder sb) {
        for (int i = 0; i < children.size(); i++) {
            if (i > 0) sb.append('\n');
            children.get(i).getPlainText(sb);
        }
    }

    @Override
    public TextBlock findBlockById(String targetId) {
        if (targetId.equals(getId())) {
            return this;
        }
        for (BlockWithOwnHeight child : children) {
            TextBlock found = child.findBlockById(targetId);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    @Override
    protected boolean onMouseRightClick(MouseInputData mid, Menu menu, Runnable changeNotificationCallback) {

        if (showBorder) {

            if (!outerArea.isPointInside(mid)) {
                return false;
            }

            if (mid.mouseY < clientArea.getTop()) {
                log.info("Title bar click: {}", this);
                buildTitleBarContextMenu(menu, changeNotificationCallback);
                menu.setVisible(true);
                return true;
            }

            int barIndex = findInsertionBarAt(mid.mouseY);
            if (barIndex >= 0) {
                log.info("Insertion bar click: {} index={}", this, barIndex);

                {
                    MenuItem hrItem = new MenuItem(menu, SWT.PUSH);
                    hrItem.setText("Add horizontal rule");
                    hrItem.addListener(SWT.Selection, event -> {
                        HorizontalRule hr = new HorizontalRule(this, null);
                        insertChildAt(barIndex, hr, true);  // Already snapshots before mutation
                        document.markContentChanged(null);
                        if (changeNotificationCallback != null) {
                            changeNotificationCallback.run();
                        }
                    });
                }

                {
                    MenuItem hrItem = new MenuItem(menu, SWT.PUSH);
                    hrItem.setText("Add heading");
                    hrItem.addListener(SWT.Selection, event -> {
                        Heading h = new Heading(this, null);
                        insertChildAt(barIndex, h, true);  // Already snapshots before mutation
                        document.markContentChanged(null);
                        if (changeNotificationCallback != null) {
                            changeNotificationCallback.run();
                        }
                    });
                }

                menu.setVisible(true);
                return true;
            }

            TextBlock child = findChildAtY(mid.mouseY);
            if (child != null) {
                return child.onMouseRightClick(mid, menu, changeNotificationCallback);
            }
        }

        return false;
    }

    @Override
    public boolean pullParentTextStyle() {
        boolean result = super.pullParentTextStyle();
        if (result) {
            insertionBarHeight = fontRef.getCharacterBodyHeight() / 2;
        }
        return result;
    }

    @Override
    protected void generateHtmlBody(ToHtmlContext ctx) {
        for (TextBlock child : children) {
            child.toHtml(ctx);
        }
    }

    @Override
    public void copyRangeToHtmlAsCommonAncestor(CopyToHtmlContext ctx) {
        BlockPairChains chains = ctx.range.getChains();

        int startChildIndex = ((BlockWithOwnHeight) chains.getDivergePointA().block).indexInParentsChildren;
        int endChildIndex = ((BlockWithOwnHeight) chains.getDivergePointB().block).indexInParentsChildren;

        // Phase 1: START_CHAIN - descend to start SoftPar
        ctx.state = CopyToHtmlContext.CopyToHtmlState.START_CHAIN;
        ctx.currentChainItem = chains.getDivergePointA();
        ctx.currentChainItem.block.copyRangeToHtml(ctx);

        // Phase 2: MIDDLE - iterate children between start and end
        ctx.state = CopyToHtmlContext.CopyToHtmlState.MIDDLE;
        for (int i = startChildIndex + 1; i < endChildIndex; i++) {
            children.get(i).toHtml(ctx);
        }

        // Phase 3: END_CHAIN - descend to end SoftPar
        ctx.state = CopyToHtmlContext.CopyToHtmlState.END_CHAIN;
        ctx.currentChainItem = chains.getDivergePointB();
        ctx.currentChainItem.block.copyRangeToHtml(ctx);
    }

    @Override
    public TextRun.CharBox buildBlocksInBetweenAndFindLastCharBox(int childIndex, SoftPar endSoftPar, ArrayList<BlockWithOwnHeight> target, TextRun.CharBox lastCharBox) {
        for (int i = childIndex; i < children.size(); i++) {

            BlockWithOwnHeight child = children.get(i);

            if (child == endSoftPar) {
                target.add(child);
                return lastCharBox;
            }

            lastCharBox = child.buildBlocksInBetweenAndFindLastCharBox(0, endSoftPar, target, lastCharBox);

            if (child.isAncestorOf(endSoftPar)) {
                return lastCharBox;
            }

            target.add(child);

        }

        if (childIndex == 0) {
            return lastCharBox;
        }

        return ((StructuralBlock) parent).buildBlocksInBetweenAndFindLastCharBox(this.indexInParentsChildren + 1, endSoftPar, target, lastCharBox);
    }

    @Override
    public boolean checkIntegrity(VerificationContext ctx) {
        boolean ok = true;

        for (int i = 0; i < children.size(); i++) {
            BlockWithOwnHeight child = children.get(i);

            if (child.parent != this) {
                log.error("checkIntegrity: child.parent != this. Child: {} #{}, Parent: {} #{}",
                        child.getClass().getSimpleName(), child.getId(),
                        this.getClass().getSimpleName(), this.getId());
                ok = false;
            }

            if (child.indexInParentsChildren != i) {
                log.error("checkIntegrity: indexInParentsChildren mismatch. Child: {} #{}, expected: {}, actual: {}",
                        child.getClass().getSimpleName(), child.getId(), i, child.indexInParentsChildren);
                ok = false;
            }

            if (!child.checkIntegrity(ctx)) {
                ok = false;
            }
        }

        return ok;
    }

    @Override
    public void handleKeyEvent(AncestorChainItem ancestorChainItem, Event event) {

        if (event.keyCode == SWT.BS && document.selectionRange != null && !document.selectionRange.isEmpty() && document.focusedSoftPar.caretBox == document.selectionRange.nextAfterEnd) {
            document.selectionRange.deleteSelection();
            document.markContentChanged(null);
            return;
        }

        // join hard pars
        if (event.keyCode == SWT.BS &&
                ancestorChainItem.beforeLast(2)
                && ancestorChainItem.getNextBlock() instanceof HardPar hardPar
                && ancestorChainItem.getNext().getNextBlock() instanceof SoftPar softPar
                && softPar.caretBox.isFirst()
                && softPar.indexInParentsChildren == 0

        ) {

            int index = hardPar.indexInParentsChildren;
            if (index > 0 && children.get(index - 1) instanceof HardPar prevHardPar) {

                for (int i = 0; i < hardPar.children.size(); i++) {
                    BlockWithOwnHeight child = hardPar.children.get(i);
                    child.setParent(prevHardPar);
                    prevHardPar.children.add(child);
                }

                removeChild(hardPar, false);

                document.markContentChanged(null);

                return;

            }

        }

        if (ancestorChainItem.beforeLast(2) && ancestorChainItem.getNextBlock() instanceof HardPar hardPar && ancestorChainItem.getNext().getNextBlock() instanceof SoftPar softPar) {
            if (event.keyCode == SWT.CR && (event.stateMask & SWT.SHIFT) == 0) {
                HardPar newHardPar = new HardPar(this, null);
                add(newHardPar);
                SoftPar newSoftPar = new SoftPar(newHardPar, null);
                newHardPar.add(newSoftPar);
                document.focusedSoftPar = newSoftPar;
                newSoftPar.onFocusReceived();
                return;
            }
        }

        super.handleKeyEvent(ancestorChainItem, event);
    }

    // ── Deep copy ─────────────────────────────────────────────────────

    @Override
    public TextBlock deepCopy(TextBlock targetParent) {
        try {
            Constructor<?> ctor = findCopyConstructor();
            StructuralBlock copy = (StructuralBlock) ctor.newInstance(targetParent, null);

            for (BlockWithOwnHeight child : children) {
                BlockWithOwnHeight childCopy = (BlockWithOwnHeight) child.deepCopy(copy);
                copy.add(childCopy);
            }
            return copy;
        } catch (Exception e) {
            throw new RuntimeException("deepCopy failed for " + getClass(), e);
        }
    }

    private Constructor<?> findCopyConstructor() {
        for (Constructor<?> ctor : getClass().getConstructors()) {
            Class<?>[] params = ctor.getParameterTypes();
            if (params.length == 2
                    && TextBlock.class.isAssignableFrom(params[0])
                    && params[1] == String.class) {
                return ctor;
            }
        }
        throw new RuntimeException("No suitable constructor found for " + getClass());
    }

}
