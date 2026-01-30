package com.sodol.japp.dsml;

public class SubscriptTextRun extends TextRun {

    public SubscriptTextRun(SoftPar parent) {
        super(parent);
    }

    @Override
    public CharBox createCharBox(SoftPar.SubTextRun owner, char ch) {
        return new SubscriptCharBox(owner, ch, getFontRef());
    }
}
