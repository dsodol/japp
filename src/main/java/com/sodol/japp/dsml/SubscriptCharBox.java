package com.sodol.japp.dsml;

import com.sodol.japp.ui.IFontRef;

public class SubscriptCharBox extends TextRun.CharBox {

    public SubscriptCharBox(SoftPar.SubTextRun subTextRun, char ch, IFontRef fontRef) {
        super(subTextRun, ch, fontRef);
    }

    @Override
    public int getBaselineShift() {
        return fontRef.getDescent();
    }
}
