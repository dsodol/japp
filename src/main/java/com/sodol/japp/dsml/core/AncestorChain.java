package com.sodol.japp.dsml.core;

public class AncestorChain extends DoubleLinkedList<AncestorChainItem> {

    public boolean contains(TextBlock block) {
        for (AncestorChainItem cur = first; cur != null; cur = cur == last ? null : cur.getNext()) {
            if (cur.block == block) return true;
        }
        return false;
    }
}
