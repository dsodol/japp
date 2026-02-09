package com.sodol.japp.dsml.struct;

import com.sodol.japp.dsml.core.SoftPar;
import com.sodol.japp.dsml.core.TextRun;

public class ChapterNumberAuto extends TextRun {
    public ChapterNumberAuto(SoftPar parent) {
        super(parent);
        append("1.1 ");
    }

    public ChapterNumberAuto(SoftPar parent, boolean autoAdd) {
        super(parent, autoAdd);
    }

    public ChapterNumberAuto(SoftPar parent, String id) {
        super(parent, id);
    }

    @Override
    public boolean isEditable() {
        return false;
    }
}
