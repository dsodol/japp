package com.sodol.japp.subapps.default_subapp.token_counter;

import com.sodol.japp.ui.dstree.DSTreeModel;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;

/**
 * Tree model for token count display.
 * Implements DSTreeModel to provide data for DSTree widget.
 */
public class TokenCountTreeModel implements DSTreeModel<TokenCountNode> {

    private static final NumberFormat NUMBER_FORMAT = NumberFormat.getIntegerInstance();

    protected final List<TokenCountNode> roots = new ArrayList<>();

    @Override
    public List<TokenCountNode> getRoots() {
        return roots;
    }

    @Override
    public List<TokenCountNode> getChildren(TokenCountNode parent) {
        return parent.getChildren();
    }

    @Override
    public String getNodeText(TokenCountNode node) {
        return node.getName();
    }

    @Override
    public Object getValue(TokenCountNode node, Enum<?> columnId) {
        TokenCountColumn col = (TokenCountColumn) columnId;
        return switch (col) {
            case NAME -> node.getName();
            case TOKENS -> formatTokenCount(node);
        };
    }

    @Override
    public void setValue(TokenCountNode node, Enum<?> columnId, Object value) {
        // Read-only tree
    }

    public void setRoot(TokenCountNode root) {
        roots.clear();
        if (root != null) {
            roots.add(root);
        }
    }

    public void clear() {
        roots.clear();
    }

    private String formatTokenCount(TokenCountNode node) {
        if (node.isDirectory()) {
            if (!node.isCountComplete()) {
                return "...";
            }
            int count = node.getAggregatedCount();
            return NUMBER_FORMAT.format(count);
        }

        int count = node.getTokenCount();
        if (count == TokenCountNode.COUNT_PENDING) {
            return "...";
        }
        if (count == TokenCountNode.COUNT_ERROR) {
            String msg = node.getErrorMessage();
            return msg != null ? msg : "Error";
        }
        if (count == TokenCountNode.COUNT_BINARY) {
            return "Binary";
        }
        return NUMBER_FORMAT.format(count);
    }
}
