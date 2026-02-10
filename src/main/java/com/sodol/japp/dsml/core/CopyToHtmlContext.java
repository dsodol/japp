package com.sodol.japp.dsml.core;

public class CopyToHtmlContext extends ToHtmlContext {

    protected boolean isCommonAncestorReached;
    protected CharBoxRange range;
    protected AncestorChainItem currentChainItem;

    public CopyToHtmlContext(StringBuilder sb, int depth, int indentSize, CharBoxRange range) {
        super(sb, depth, indentSize);
        this.range = range;
        currentChainItem = range.commonAncestor.ancestorChain.first;
    }

}
