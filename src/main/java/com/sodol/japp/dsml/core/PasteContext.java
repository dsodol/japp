package com.sodol.japp.dsml.core;

public class PasteContext {

    protected boolean isCommonAncestorReached;
    protected DsmlGenericDocument doc;
    protected CharBoxRange range;
    protected AncestorChainItem currentChainItem;

    public PasteContext(DsmlGenericDocument doc) {
        this.doc = doc;
        this.range = doc.selectionRange;
    }


}
