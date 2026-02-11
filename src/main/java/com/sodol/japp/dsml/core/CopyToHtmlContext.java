package com.sodol.japp.dsml.core;

public class CopyToHtmlContext extends ToHtmlContext {

    protected boolean isCommonAncestorReached;
    protected CharBoxRange range;
    protected AncestorChainItem currentChainItem;
    protected CopyToHtmlState state;

    public enum CopyToHtmlState {START_CHAIN, MIDDLE, END_CHAIN}

    public CopyToHtmlContext(CharBoxRange range) {
        this(new StringBuilder(), 0, 1, range);
    }

    public CopyToHtmlContext(StringBuilder sb, int depth, int indentSize, CharBoxRange range) {
        super(sb, depth, indentSize);
        this.range = range;
        currentChainItem = range.commonAncestor.getAncestorChain().first;
    }

}
