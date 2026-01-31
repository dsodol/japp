package com.sodol.japp.dsml;

import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

public class EOL extends TextRun {
    public EOL(SoftPar parent) {
        super(parent);
        append("↵");
    }

    @Override
    public CharBox createCharBox(SoftPar.SubTextRun owner, char ch) {
        return new EolCharBox(owner, ch, getFontRef());
    }

    public class EolCharBox extends TextRun.CharBox {

        public EolCharBox(SoftPar.SubTextRun subTextRun, char ch, IFontRef fontRef) {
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
