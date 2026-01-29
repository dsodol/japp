package com.sodol.japp.dsml;

import com.sodol.japp.ui.LogicalFontData;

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

    public void parseMarkdown(com.vladsch.flexmark.util.ast.Node node, LogicalFontData fontData) {
        for (com.vladsch.flexmark.util.ast.Node child = node.getFirstChild(); child != null; child = child.getNext()) {
            if (child instanceof com.vladsch.flexmark.ast.ListItem) {
                ListItem item = createItem();
                item.setText(extractPlainText(child));
            }
        }
    }

    protected abstract ListItem createItem();
}
