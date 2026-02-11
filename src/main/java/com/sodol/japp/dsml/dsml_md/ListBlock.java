package com.sodol.japp.dsml.dsml_md;


import com.sodol.japp.dsml.core.StructuralBlock;

import java.util.List;

public abstract class ListBlock extends StructuralBlock {
    public ListBlock(StructuralBlock parent, String id) {
        super(parent, id);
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

}
