package com.sodol.japp.dsml;

import java.util.ArrayList;
import java.util.Collections;

/**
 * Given two TextBlocks in the same document, builds their ancestor chains,
 * finds the common ancestor, and provides indexed access to the tails
 * (the diverging portions below the common ancestor).
 * <p>
 * Chains are stored root-to-leaf. The tails start at tailStart index:
 * tailA[0] and tailB[0] are the direct children of the common ancestor
 * leading to blocks A and B respectively.
 */
public class BlockPairChains {

    private final BlockWithOwnHeight commonAncestor;
    private ArrayList<TextBlock> chainA;
    private ArrayList<TextBlock> chainB;
    private final int tailStart;

    public BlockPairChains(TextBlock a, TextBlock b) {
        chainA = buildChain(a);
        chainB = buildChain(b);

        int limit = Math.min(chainA.size(), chainB.size());
        int commonEnd = 0;
        while (commonEnd < limit && chainA.get(commonEnd) == chainB.get(commonEnd)) {
            commonEnd++;
        }
        this.commonAncestor = (BlockWithOwnHeight) chainA.get(commonEnd - 1);
        this.tailStart = commonEnd;
    }

    public BlockWithOwnHeight getCommonAncestor() {
        return commonAncestor;
    }

    public TextBlock getTailA(int index) {
        return chainA.get(tailStart + index);
    }

    public TextBlock getTailB(int index) {
        return chainB.get(tailStart + index);
    }

    public int getTailASize() {
        return chainA.size() - tailStart;
    }

    public int getTailBSize() {
        return chainB.size() - tailStart;
    }

    public void exchangeBandA() {
        ArrayList<TextBlock> temp = chainA;
        chainA = chainB;
        chainB = temp;
    }

    public boolean isABeforeB() {
        BlockWithOwnHeight childA = (BlockWithOwnHeight) getTailA(0);
        BlockWithOwnHeight childB = (BlockWithOwnHeight) getTailB(0);
        return childA.indexInParentsChildren < childB.indexInParentsChildren;
    }

    private static ArrayList<TextBlock> buildChain(TextBlock block) {
        ArrayList<TextBlock> chain = new ArrayList<>();
        TextBlock current = block;
        while (current != null) {
            chain.add(current);
            current = current.parent;
        }
        Collections.reverse(chain);
        return chain;
    }
}
