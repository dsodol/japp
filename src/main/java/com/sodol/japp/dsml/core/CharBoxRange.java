package com.sodol.japp.dsml.core;

import com.sodol.japp.dsml.core.cascading_text_style.CTS_Field_Enum;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;

import java.util.*;

public class CharBoxRange {

    // start is always before nextAfterEnd in document order
    protected TextRun.CharBox start;
    protected TextRun.CharBox end;          // Last CharBox in selection (null if empty)
    protected TextRun.CharBox nextAfterEnd; // The caret position (excluded from selection)

    protected BlockPairChains chains;
    protected TextBlock commonAncestor;

    // if start and end are in the same softpar, blocksInBetween is empty.
    // otherwise, contains all the blocks between the starts' softpar and the end's,
    // AND INCLUDES THE end's soft par.
    protected ArrayList<BlockWithOwnHeight> blocksInBetween;

    protected List<TextRun> textRuns;

    public CharBoxRange(TextRun.CharBox anchor, TextRun.CharBox caret) {
        blocksInBetween = new ArrayList<>();

        // Empty selection check
        if (anchor == caret) {
            start = anchor;
            end = null;
            nextAfterEnd = caret;
            return;
        }

        // Determine order
        if (isAnchorBeforeCaret(anchor, caret)) {
            start = anchor;
            nextAfterEnd = caret;
        } else {
            start = caret;
            nextAfterEnd = anchor;
        }

        buildBlocksInBetweenAndSetEnd();
    }

    public boolean isEmpty() {
        return end == null;
    }

    public boolean isSame(TextRun.CharBox a, TextRun.CharBox b) {
        if (a == start && b == nextAfterEnd) {
            return true;
        }
        if (b == start && a == nextAfterEnd) {
            return true;
        }
        return false;
    }

    protected boolean isAnchorBeforeCaret(TextRun.CharBox anchor, TextRun.CharBox caret) {
        if (anchor.getSoftPar() == caret.getSoftPar()) {
            commonAncestor = anchor.getSoftPar();
            return anchor.getSoftPar().isCharBoxBefore(anchor, caret);
        } else {
            chains = new BlockPairChains(anchor.getSoftPar(), caret.getSoftPar());
            commonAncestor = (StructuralBlock) chains.getCommonAncestor();
            return chains.isABeforeB();
        }
    }

    protected void buildBlocksInBetweenAndSetEnd() {
        SoftPar startSoftPar = start.getSoftPar();
        SoftPar endSoftPar = nextAfterEnd.getSoftPar();

        if (startSoftPar == endSoftPar) {
            // Same SoftPar: end is simply prev of nextAfterEnd
            end = nextAfterEnd.prev;
            return;
        }

        // Different SoftPars: use polymorphic method
        StructuralBlock parent = (StructuralBlock) startSoftPar.parent;
        int childIndex = startSoftPar.indexInParentsChildren + 1;

        TextRun.CharBox lastCharBox = parent.buildBlocksInBetweenAndFindLastCharBox(
                childIndex, endSoftPar, blocksInBetween, null);

        // If nextAfterEnd is at start of endSoftPar, end is in previous block
        // If nextAfterEnd is mid-SoftPar, end is nextAfterEnd.prev in endSoftPar
        if (nextAfterEnd.prev != null && nextAfterEnd.prev.getSoftPar() == endSoftPar) {
            end = nextAfterEnd.prev;
        } else {
            end = lastCharBox;
        }
    }

    public TextRun.CharBox getStart() {
        return start;
    }

    public TextRun.CharBox getEnd() {
        return end;
    }

    public TextRun.CharBox getNextAfterEnd() {
        return nextAfterEnd;
    }

    public TextBlock getCommonAncestor() {
        return commonAncestor;
    }

    public BlockPairChains getChains() {
        return chains;
    }

    public ArrayList<BlockWithOwnHeight> getBlocksInBetween() {
        return blocksInBetween;
    }

    public void markSelectionForBlocksInBetween(boolean inSelection) {
        for (int i = 0; i < blocksInBetween.size(); i++) {
            BlockWithOwnHeight block = blocksInBetween.get(i);
            block.inSelection = inSelection;
        }
    }

    public TextRun.CharBox buildTextRuns(TextRun.CharBox selectionAnchor) {

        boolean isSelectionAnchorAtStart = selectionAnchor == start;

        if (textRuns != null) {
            if (isSelectionAnchorAtStart) {
                return start;
            } else {
                return nextAfterEnd;
            }
        }

        TextRun.CharBox result = selectionAnchor;

        textRuns = new LinkedList<>();

        if (isEmpty()) {
            return result;
        }

        // Prepare snapshot of the SoftPar being modified
        start.getSoftPar().getDocument().prepareSnapshot(start.getSoftPar());

        // split end run FIRST if needed - update nextAfterEnd
        splitEndTextRunIfNeeded();

        // split start text run if needed AFTER THE END's text run - update start
        splitStartTextRunIfNeeded();

        if (isSelectionAnchorAtStart) {
            result = start;
        } else {
            result = nextAfterEnd;
        }

        // iterate blocksInBetween

        SoftPar startSoftPar = start.getSoftPar();
        SoftPar endSoftPar = end.getSoftPar();
        TextRun endTextRun = end.getTextRun();

        // if it's a single softPar
        if (startSoftPar == endSoftPar) {
            iterateSingleSoftPar(endTextRun);
            return result;
        }

        // iterate start soft par
        iterateStartSoftPar(startSoftPar);

        // iterate blocks between
        iterateBlocksBetween(endSoftPar);

        // iterate end soft par
        iterateEndSoftPar(endSoftPar, endTextRun);

        return result;
    }

    protected void iterateSingleSoftPar(TextRun endTextRun) {
        TextRun run = start.getTextRun();
        while (run != endTextRun) {
            textRuns.add(run);
            run = run.next;
        }
        textRuns.add(endTextRun);
    }

    protected void iterateStartSoftPar(SoftPar startSoftPar) {
        TextRun run = start.getTextRun();
        while (run != null) {
            textRuns.add(run);
            if (run == startSoftPar.eol) break;
            run = run.next;
        }
    }

    protected void iterateBlocksBetween(SoftPar endSoftPar) {
        for (BlockWithOwnHeight block : blocksInBetween) {
            if (block == endSoftPar) {
                continue;
            }
            if (block instanceof SoftPar softPar) {
                TextRun run = softPar.textRuns.first;
                while (run != null) {
                    textRuns.add(run);
                    if (run == softPar.eol) break;
                    run = run.next;
                }
            }
        }
    }

    protected void iterateEndSoftPar(SoftPar endSoftPar, TextRun endTextRun) {
        TextRun run = endSoftPar.textRuns.first;
        while (run != endTextRun) {
            textRuns.add(run);
            run = run.next;
        }
        textRuns.add(endTextRun);
    }

    protected void splitEndTextRunIfNeeded() {
        TextRun endRun = nextAfterEnd.getTextRun();

        // No split needed if nextAfterEnd is already at TextRun boundary
        // (also covers EOL case - EOL has one CharBox, always first)
        if (nextAfterEnd == endRun.charBoxes.first) {
            return;
        }

        // Split: new run contains nextAfterEnd onward
        TextRun afterRun = endRun.splitTextRunAt(nextAfterEnd);

        // Update nextAfterEnd to the new CharBox (first of new run)
        nextAfterEnd = afterRun.charBoxes.first;

        // end stays valid - it's now endRun.charBoxes.last
        // Don't commit here - caller will commit after all mutations complete
    }

    protected void splitStartTextRunIfNeeded() {
        TextRun startRun = start.getTextRun();

        if (start == startRun.charBoxes.first) {
            return;
        }

        TextRun newStartRun = startRun.splitTextRunAt(start);
        start = newStartRun.charBoxes.first;

        end = nextAfterEnd.prev;
        // Don't commit here - caller will commit after all mutations complete
    }

    // ── Style operations (call after buildTextRuns) ─────────────────

    /**
     * Determines whether a boolean style should be applied or removed.
     * Call after buildTextRuns().
     *
     * @return true if style should be applied (not all TextRuns have it),
     * false if style should be removed (all TextRuns have it)
     */
    public boolean shouldApplyStyle(CTS_Field_Enum field) {
        for (TextRun run : textRuns) {
            Boolean value = run.cascadingTextStyle.getFontStyle().getBooleanField(field);
            if (value == null || !value) {
                return true;
            }
        }
        return false;
    }

    /**
     * Applies or removes a boolean style on all TextRuns in this range.
     * Call after buildTextRuns().
     *
     * @param field the style field to modify
     * @param apply true to apply the style, false to remove it
     */
    public void applyStyle(CTS_Field_Enum field, boolean apply) {
        for (TextRun run : textRuns) {
            CascadingTextStyle cts = new CascadingTextStyle(run.cascadingTextStyle);
            cts.getFontStyle().setBooleanField(field, apply ? true : null);
            run.setCascadingTextStyle(cts);
        }
    }

    // returns top-level blocks from the blocks in between, that is,
    // those whose parents are not in the blocks between
    public Set<TextBlock> getTopLevelBlocks() {
        Set<TextBlock> set = new HashSet<>(blocksInBetween);
        Set<TextBlock> result = new HashSet<>();
        for (TextBlock block : blocksInBetween) {
            TextBlock parent = block.parent;
            if (parent == null) {
                result.add(block);
            } else {
                if (!set.contains(parent)) {
                    result.add(block);
                }
            }
        }
        return result;
    }

    // ── Deletion ─────────────────────────────────────────────────────

    /**
     * Deletes all content in the selection and joins remaining content.
     * Returns the new caret position (at the join point).
     */
    public TextRun.CharBox deleteSelection() {
        if (isEmpty()) {
            return start;
        }

        SoftPar startSoftPar = start.getSoftPar();
        SoftPar endSoftPar = nextAfterEnd.getSoftPar();

        // Snapshot for undo
        startSoftPar.getDocument().markContentChanged(null);

        // Single SoftPar case
        if (startSoftPar == endSoftPar) {
            return deleteSingleSoftPar(startSoftPar);
        }

        // Cross-SoftPar case
        return deleteCrossSoftPar(startSoftPar, endSoftPar);
    }

    protected TextRun.CharBox deleteSingleSoftPar(SoftPar softPar) {
        TextRun startRun = start.getTextRun();
        TextRun endRun = end.getTextRun();

        // Collect runs to remove
        List<TextRun> toRemove = new ArrayList<>();
        TextRun run = startRun;
        while (run != endRun) {
            toRemove.add(run);
            run = run.next;
        }
        toRemove.add(endRun);

        // Remove them
        for (TextRun r : toRemove) {
            softPar.textRuns.remove(r);
        }

        // Reconnect CharBox chain
        if (start.prev != null) {
            start.prev.next = nextAfterEnd;
        }
        nextAfterEnd.prev = start.prev;

        return nextAfterEnd;
    }

    protected TextRun.CharBox deleteCrossSoftPar(SoftPar startSoftPar, SoftPar endSoftPar) {
        deleteTailRuns(startSoftPar);
        deleteTopLevelBlocks();
        deleteHeadRuns(endSoftPar);
        return joinSoftPars(startSoftPar, endSoftPar);
    }

    protected void deleteTailRuns(SoftPar softPar) {
        TextRun run = start.getTextRun();
        List<TextRun> toRemove = new ArrayList<>();
        while (run != softPar.eol) {
            toRemove.add(run);
            run = run.next;
        }
        for (TextRun r : toRemove) {
            softPar.textRuns.remove(r);
        }
    }

    protected void deleteTopLevelBlocks() {
        List<BlockWithOwnHeight> sorted = new ArrayList<>();
        for (TextBlock b : getTopLevelBlocks()) {
            if (b instanceof BlockWithOwnHeight bwoh) {
                sorted.add(bwoh);
            }
        }
        sorted.sort((a, b) -> Integer.compare(b.indexInParentsChildren, a.indexInParentsChildren));
        for (BlockWithOwnHeight block : sorted) {
            if (block.parent instanceof StructuralBlock parent) {
                parent.removeChild(block, false);
            }
        }
    }

    protected void deleteHeadRuns(SoftPar softPar) {
        TextRun endRun = end.getTextRun();
        TextRun run = softPar.textRuns.first;
        List<TextRun> toRemove = new ArrayList<>();
        while (run != endRun) {
            toRemove.add(run);
            run = run.next;
        }
        toRemove.add(endRun);
        for (TextRun r : toRemove) {
            softPar.textRuns.remove(r);
        }
    }

    protected TextRun.CharBox joinSoftPars(SoftPar startSoftPar, SoftPar endSoftPar) {
        TextRun.CharBox newCaretBox = null;
        TextRun run = endSoftPar.textRuns.first;
        while (run != endSoftPar.eol) {
            TextRun copy = run.copyTo(startSoftPar);
            startSoftPar.addTextRun(copy);
            if (newCaretBox == null) {
                newCaretBox = copy.charBoxes.first;
            }
            run = run.next;
        }

        if (endSoftPar.parent instanceof StructuralBlock parent) {
            parent.removeChild(endSoftPar, false);
        }

        if (start.prev != null) {
            start.prev.next = newCaretBox != null ? newCaretBox : startSoftPar.eol.charBoxes.first;
            (newCaretBox != null ? newCaretBox : startSoftPar.eol.charBoxes.first).prev = start.prev;
        }

        return newCaretBox != null ? newCaretBox : startSoftPar.eol.charBoxes.first;
    }

    @Override
    public String toString() {
        return "CharBoxRange{" +
                "start=" + start +
                ", end=" + end +
                ", nextAfterEnd=" + nextAfterEnd +
                ", blocksInBetween.size=" + blocksInBetween.size() +
                '}';
    }
}
