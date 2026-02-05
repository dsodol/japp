package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.SoftPar;
import com.sodol.japp.dsml.TextBlock;

public class Title extends SoftPar {
    public Title(TextBlock parent) {
        super(parent);
        int size = parent.getCascadingTextStyle().getFontStyle().getSize();
        this.getCascadingTextStyle().getFontStyle().setSize(size * 2);
        pullParentTextStyleForced();
    }
}
