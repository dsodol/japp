package com.sodol.japp.dsml;

import java.util.ArrayList;
import java.util.List;

public class SoftPar extends TextBlock {

    protected final List<CharGrid.CharGridLine> lines = new ArrayList<>();

    public SoftPar(TextBlock parent) {
        super(parent);
    }

    @Override
    protected String getHtmlTag() {
        return "div";
    }

}
