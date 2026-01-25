package com.sodol.japp.dsml;

public class HardPar extends StructuralBlock {
    public HardPar(StructuralBlock parent) {
        super(parent);
    }

    @Override
    protected String getHtmlTag() {
        return "p";
    }
}
