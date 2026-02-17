package com.sodol.japp.dsml.core;

import java.util.ArrayList;

public class BlockIndexPath {
    public ArrayList<Integer> path;

    public BlockIndexPath(AncestorChain ancestorChain) {
        AncestorChainItem item = ancestorChain.first.getNext();
        while (item != null) {
            path.add(((BlockWithOwnHeight) item.block).indexInParentsChildren);
            item = item.getNext();
        }
    }
    
}
