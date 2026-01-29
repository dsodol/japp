package com.sodol.japp.dsml;

public class ListItem extends StructuralBlock {

    protected ListItem previous;
    protected SoftPar softPar;

    public ListItem(StructuralBlock parent) {
        super(parent);
        softPar = new SoftPar(this);
    }

    public void setText(String text) {
        new TextRun(softPar).append(text);
    }

    @Override
    public ListBlock getParent() {
        return (ListBlock) super.getParent();
    }
}
