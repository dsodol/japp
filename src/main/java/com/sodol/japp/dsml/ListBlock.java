package com.sodol.japp.dsml;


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
}
