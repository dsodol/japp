package com.sodol.japp.dsml;

import java.util.ArrayList;

public class CharBoxRange {

    // start is always less or equals end
    protected TextRun.CharBox start;
    protected TextRun.CharBox end;

    protected BlockPairChains chains;
    protected StructuralBlock commonAncestor;

    protected ArrayList<BlockWithOwnHeight> blocksInBetween;

    public CharBoxRange(TextRun.CharBox a, TextRun.CharBox b) {
        start = a;
        end = b;

        if (!isProperOrder()) {
            TextRun.CharBox c = end;
            end = start;
            start = c;
        }

        buildBlocksInBetween();
    }

    public boolean isSame(TextRun.CharBox a, TextRun.CharBox b) {
        if (a == start && b == end) {
            return true;
        }
        if (b == start && a == end) {
            return true;
        }

        return false;
    }

    protected void buildBlocksInBetween() {
        blocksInBetween = new ArrayList<>();

        SoftPar startSoftPar = start.getSoftPar();
        SoftPar endSoftPar = end.getSoftPar();

        if (startSoftPar == endSoftPar) return;

        StructuralBlock parent = (StructuralBlock) startSoftPar.parent;
        int childIndex = startSoftPar.indexInParentsChildren + 1;

        walk(parent, childIndex, endSoftPar);
    }

    private void walk(StructuralBlock parent, int childIndex, SoftPar endSoftPar) {
        while (parent != null) {
            if (childIndex >= parent.getChildren().size()) {
                childIndex = parent.indexInParentsChildren + 1;
                parent = (parent.parent instanceof StructuralBlock sb) ? sb : null;
                continue;
            }

            BlockWithOwnHeight child = parent.getChildren().get(childIndex);

            if (child == endSoftPar) {
                return;
            }

            if (child.isAncestorOf(endSoftPar)) {
                parent = (StructuralBlock) child;
                childIndex = 0;
                continue;
            }

            addSubtree(child);
            childIndex++;
        }
    }

    private void addSubtree(BlockWithOwnHeight block) {
        blocksInBetween.add(block);
        if (block instanceof StructuralBlock sb) {
            for (BlockWithOwnHeight child : sb.getChildren()) {
                addSubtree(child);
            }
        }
    }

    protected boolean isProperOrder() {
        if (start.getSoftPar() == end.getSoftPar()) {
            boolean result = start.getSoftPar().isCharBoxBefore(start, end);
            return result;
        } else {
            chains = new BlockPairChains(start.getSoftPar(), end.getSoftPar());
            commonAncestor = (StructuralBlock) chains.getCommonAncestor();
            boolean result = chains.isABeforeB();
            return result;
        }

    }

    public TextRun.CharBox getStart() {
        return start;
    }

    public TextRun.CharBox getEnd() {
        return end;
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
}
