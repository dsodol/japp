package com.sodol.japp.dsml.extended;

import com.sodol.japp.dsml.core.HardPar;
import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.StructuralBlock;
import com.sodol.japp.dsml.core.cascading_text_style.CascadingTextStyle;

public class Heading extends HardPar {

    protected int level;

    public Heading(StructuralBlock parent) {
        super(parent);
        init();
    }

    public Heading(StructuralBlock parent, boolean autoAdd) {
        super(parent, autoAdd);
        init();
    }

    public void init() {
        new SoftPar(this);
        setLevel(1);
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
        int fontSize = switch (level) {
            case 1 -> 20;
            case 2 -> 16;
            case 3 -> 14;
            default -> 12;
        };

        CascadingTextStyle cts = new CascadingTextStyle();
        cts.getFontStyle().setSize((int) (fontSize));
        cts.getFontStyle().setBold(true);
        this.setCascadingTextStyle(cts);
    }
}
