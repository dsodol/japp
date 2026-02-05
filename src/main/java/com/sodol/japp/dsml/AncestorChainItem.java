package com.sodol.japp.dsml;

public class AncestorChainItem implements DoubleLinkedListItem<AncestorChainItem> {

    public final TextBlock block;

    private AncestorChainItem prev;
    private AncestorChainItem next;

    public AncestorChainItem(TextBlock block) {
        this.block = block;
    }

    @Override
    public AncestorChainItem getNext() {
        return next;
    }

    @Override
    public AncestorChainItem getPrev() {
        return prev;
    }

    @Override
    public void setNext(AncestorChainItem next) {
        this.next = next;
    }

    @Override
    public void setPrev(AncestorChainItem prev) {
        this.prev = prev;
    }
}
