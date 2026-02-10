package com.sodol.japp.dsml.core;

/**
 * Given two TextBlocks in the same document, finds their common ancestor
 * and determines their relative order.
 * <p>
 * Uses the existing AncestorChain on each TextBlock rather than rebuilding chains.
 */
public class BlockPairChains {

    private final BlockWithOwnHeight commonAncestor;
    private final AncestorChainItem divergePointA;
    private final AncestorChainItem divergePointB;

    public BlockPairChains(TextBlock a, TextBlock b) {
        AncestorChainItem itemA = a.getAncestorChain().first;
        AncestorChainItem itemB = b.getAncestorChain().first;

        AncestorChainItem lastCommon = null;
        while (itemA != null && itemB != null && itemA.block == itemB.block) {
            lastCommon = itemA;
            itemA = itemA.getNext();
            itemB = itemB.getNext();
        }

        this.commonAncestor = (BlockWithOwnHeight) lastCommon.block;
        this.divergePointA = itemA;
        this.divergePointB = itemB;
    }

    public BlockWithOwnHeight getCommonAncestor() {
        return commonAncestor;
    }

    public boolean isABeforeB() {
        BlockWithOwnHeight childA = (BlockWithOwnHeight) divergePointA.block;
        BlockWithOwnHeight childB = (BlockWithOwnHeight) divergePointB.block;
        return childA.indexInParentsChildren < childB.indexInParentsChildren;
    }

    public AncestorChainItem getDivergePointA() {
        return divergePointA;
    }

    public AncestorChainItem getDivergePointB() {
        return divergePointB;
    }
}
