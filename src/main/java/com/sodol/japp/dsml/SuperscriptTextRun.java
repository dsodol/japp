package com.sodol.japp.dsml;

public class SuperscriptTextRun extends TextRun {

    public SuperscriptTextRun(SoftPar parent) {
        super(parent);
    }

    @Override
    public CharBox createCharBox(SoftPar.SubTextRun owner, char ch) {
        return new SuperscriptCharBox(owner, ch, getFontRef());
    }
}
