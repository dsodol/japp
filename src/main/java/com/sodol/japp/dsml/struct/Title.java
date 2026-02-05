package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.SoftPar;
import com.sodol.japp.dsml.TextBlock;
import com.sodol.japp.dsml.cascading_text_style.CascadingTextStyle;

public class Title extends SoftPar {
    public Title(TextBlock parent) {
        super(parent);
        int size = parent.getTextStyle().fontStyle().size();
        CascadingTextStyle cts = new CascadingTextStyle();
        cts.getFontStyle().setSize(size * 2);
        cts.getFontStyle().setBold(true);
        this.setCascadingTextStyle(cts);
    }
}
