package com.sodol.japp.dsml;

import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

public class BOL extends TextRun {
    public BOL(SoftPar parent) {
        super(parent);
        append("↵");
    }

    @Override
    public CharBox createCharBox(SoftPar.SubTextRun owner, char ch) {
        return new BolCharBox(owner, ch, getFontRef());
    }

    public class BolCharBox extends CharBox {

        public BolCharBox(SoftPar.SubTextRun subTextRun, char ch, IFontRef fontRef) {
            super(subTextRun, ch, fontRef);
        }

        @Override
        public void render(IDrawingSurface canvas, int x, int y) {
            if (subTextRun.getTextRun().getParent().getDocument().showEols) {
                super.render(canvas, x, y);
            }
        }
    }

}
