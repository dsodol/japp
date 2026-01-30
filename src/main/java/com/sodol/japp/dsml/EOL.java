package com.sodol.japp.dsml;

public class EOL extends TextRun {
    public EOL(SoftPar parent) {
        super(parent);
        append("↵");
    }

    @Override
    public CharBox createCharBox(SoftPar.SubTextRun owner, char ch) {
        return new EolCharBox(owner, ch, getFontRef());
    }
}
