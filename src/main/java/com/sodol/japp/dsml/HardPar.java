package com.sodol.japp.dsml;

public class HardPar extends TextBlock {
    public HardPar(TextBlock parent) {
        super(parent);
    }

    @Override
    protected String getHtmlTag() {
        return "p";
    }
}
