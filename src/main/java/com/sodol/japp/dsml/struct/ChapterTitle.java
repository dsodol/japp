package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.TextBlock;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;

public class ChapterTitle extends SoftPar {
    public ChapterTitle(TextBlock parent) {
        super(parent);
        initStyle();
    }

    public ChapterTitle(TextBlock parent, String id) {
        super(parent, id);
        initStyle();
    }

    private void initStyle() {
        int size = parent.getTextStyle().fontStyle().size();
        CascadingTextStyle cts = new CascadingTextStyle();
        cts.getFontStyle().setSize((int) (size * 1.5));
        cts.getFontStyle().setBold(true);
        this.setCascadingTextStyle(cts);
    }
}
