package com.sodol.japp.dsml.extended;


import com.sodol.japp.dsml.core.StructuralBlock;

import java.util.List;

public abstract class ListBlock extends StructuralBlock {
    public ListBlock(StructuralBlock parent) {
        super(parent);
        this.indents.left = getFontRef().getTextWidth("WW");
    }

    @SuppressWarnings("unchecked")
    public List<ListItem> getListItems() {
        return (List<ListItem>) (List<?>) children;
    }

    public abstract ListItem createItem();

    // ── Plain text extraction ───────────────────────────────────────

    /**
     * Specialized — parent calls this with appropriate indent.
     */
    public void getPlainText(StringBuilder sb, String indent) {
        for (int i = 0; i < children.size(); i++) {
            if (i > 0) sb.append('\n');
            ((ListItem) children.get(i)).getPlainText(sb, indent);
        }
    }

    @Override
    public void getPlainText(StringBuilder sb) {
        getPlainText(sb, "");
    }

    /**
     * Specialized selection-aware — parent calls this with appropriate indent.
     */
    public void getSelectionPlainText(StringBuilder sb, String indent) {
        boolean first = true;
        for (int i = 0; i < children.size(); i++) {
            ListItem item = (ListItem) children.get(i);
            if (item.inSelection) {
                if (!first) sb.append('\n');
                item.getPlainText(sb, indent);
                first = false;
            } else if (item.containsSelectionStart || item.containsSelectionEnd) {
                if (!first) sb.append('\n');
                item.getSelectionPlainText(sb, indent);
                first = false;
            }
        }
    }

    @Override
    public void getSelectionPlainText(StringBuilder sb) {
        getSelectionPlainText(sb, "");
    }
}
