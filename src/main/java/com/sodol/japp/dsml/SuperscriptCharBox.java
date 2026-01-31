package com.sodol.japp.dsml;

import com.sodol.japp.ui.IFontRef;

public class SuperscriptCharBox extends TextRun.CharBox {

    public SuperscriptCharBox(SoftPar.SubTextRun subTextRun, char ch, IFontRef fontRef) {
        super(subTextRun, ch, fontRef);
    }

    @Override
    public int getBaselineShift() {
        return -(int) (fontRef.getAscent() * 0.43);
    }
}
