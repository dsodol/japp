package com.sodol.japp.dsml;

import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

public class EOL extends TextRun {

    public EOL(SoftPar parent, boolean autoAdd) {
        super(parent, autoAdd);
        append("↵");
    }

    public EOL(SoftPar parent) {
        super(parent);
    }

    @Override
    public CharBox createCharBox(char ch) {
        return new EolCharBox(ch);
    }

    public class EolCharBox extends TextRun.CharBox {

        public EolCharBox(char ch) {
            super(ch);
        }

        @Override
        public void render(IDrawingSurface canvas, int x, int y) {
            //if (subTextRun.getTextRun().getParent().getDocument().showEols) {
            //    super.render(canvas, x, y);
            //}
        }
    }

}
