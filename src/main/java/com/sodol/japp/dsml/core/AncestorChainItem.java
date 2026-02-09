package com.sodol.japp.dsml.core;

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

    public TextBlock getNextBlock() {
        if (next == null) {
            return null;
        }
        return next.block;
    }

    public boolean isLast() {
        return next == null;
    }

    public boolean beforeLast() {
        return next != null && next.next == null;
    }

    public boolean beforeLast(int n) {
        AncestorChainItem current = this;
        for (int i = 0; i < n; i++) {
            current = current.next;
            if (current == null) return false;
        }
        return current.next == null;
    }
}
