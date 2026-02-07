package com.sodol.japp.dsml;

import java.util.ArrayList;

public class CharBoxRange {

    // start is always before nextAfterEnd in document order
    protected TextRun.CharBox start;
    protected TextRun.CharBox end;          // Last CharBox in selection (null if empty)
    protected TextRun.CharBox nextAfterEnd; // The caret position (excluded from selection)

    protected BlockPairChains chains;
    protected StructuralBlock commonAncestor;

    protected ArrayList<BlockWithOwnHeight> blocksInBetween;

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

    public StructuralBlock getCommonAncestor() {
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
