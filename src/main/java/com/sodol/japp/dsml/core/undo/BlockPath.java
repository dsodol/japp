package com.sodol.japp.dsml.core.undo;

import com.sodol.japp.dsml.core.BlockWithOwnHeight;
import com.sodol.japp.dsml.core.DsmlGenericDocument;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.TextBlock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Structural path from Document root to a block.
 * Uses child indices at each level, e.g., [0, 2, 1] means
 * document.children[0].children[2].children[1].
 */
public class BlockPath {

    private final int[] indices;

    public BlockPath(int[] indices) {
        this.indices = indices;
    }

    /**
     * Builds a path from the given block up to the Document root.
     */
    public static BlockPath of(TextBlock block) {
        List<Integer> indexList = new ArrayList<>();
        TextBlock current = block;

        while (current.getParent() != null) {
            TextBlock parent = current.getParent();
            if (parent instanceof StructuralBlock structuralBlock) {
                int index = structuralBlock.getChildren().indexOf(current);
                indexList.add(0, index);
            }
            current = parent;
        }

        int[] arr = new int[indexList.size()];
        for (int i = 0; i < indexList.size(); i++) {
            arr[i] = indexList.get(i);
        }
        return new BlockPath(arr);
    }

    /**
     * Computes a relative path from ancestor to descendant.
     * Returns null if ancestor is not actually an ancestor of descendant.
     */
    public static int[] computeRelativePath(TextBlock ancestor, TextBlock descendant) {
        BlockPath ancestorPath = BlockPath.of(ancestor);
        BlockPath descendantPath = BlockPath.of(descendant);

        if (descendantPath.indices.length <= ancestorPath.indices.length) {
            return null;
        }

        for (int i = 0; i < ancestorPath.indices.length; i++) {
            if (ancestorPath.indices[i] != descendantPath.indices[i]) {
                return null;
            }
        }

        int relativeLength = descendantPath.indices.length - ancestorPath.indices.length;
        int[] relative = new int[relativeLength];
        System.arraycopy(descendantPath.indices, ancestorPath.indices.length, relative, 0, relativeLength);
        return relative;
    }

    /**
     * Walks a relative path from the given block.
     */
    public static TextBlock walkRelativePath(TextBlock from, int[] relativePath) {
        TextBlock current = from;
        for (int idx : relativePath) {
            if (current instanceof StructuralBlock sb) {
                List<? extends BlockWithOwnHeight> children = sb.getChildren();
                if (idx < 0 || idx >= children.size()) {
                    return null;
                }
                current = children.get(idx);
            } else {
                return null;
            }
        }
        return current;
    }

    /**
     * Resolves this path from the Document, returning the target block.
     */
    public TextBlock resolve(DsmlGenericDocument doc) {
        TextBlock current = doc;
        for (int idx : indices) {
            if (current instanceof StructuralBlock sb) {
                List<? extends BlockWithOwnHeight> children = sb.getChildren();
                if (idx < 0 || idx >= children.size()) {
                    return null;
                }
                current = children.get(idx);
            } else {
                return null;
            }
        }
        return current;
    }

    /**
     * Resolves the parent of the target block (all indices except the last).
     */
    public StructuralBlock resolveParent(DsmlGenericDocument doc) {
        if (indices.length == 0) {
            return doc;
        }

        TextBlock current = doc;
        for (int i = 0; i < indices.length - 1; i++) {
            if (current instanceof StructuralBlock sb) {
                List<? extends BlockWithOwnHeight> children = sb.getChildren();
                if (indices[i] < 0 || indices[i] >= children.size()) {
                    return null;
                }
                current = children.get(indices[i]);
            } else {
                return null;
            }
        }
        return (current instanceof StructuralBlock sb) ? sb : null;
    }

    /**
     * Returns the last index (position of target block within its parent).
     */
    public int lastIndex() {
        if (indices.length == 0) {
            return -1;
        }
        return indices[indices.length - 1];
    }

    public int[] getIndices() {
        return indices;
    }

    public int depth() {
        return indices.length;
    }

    @Override
    public String toString() {
        return "BlockPath" + Arrays.toString(indices);
    }
}
