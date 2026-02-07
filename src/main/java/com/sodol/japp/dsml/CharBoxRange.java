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
            chains.exchangeBandA();
        }

        buildBlocksInBetween();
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
}
