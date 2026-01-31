package com.sodol.japp.dsml;

import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

/**
 * CharBox for the EOL ("↵") glyph. Always occupies space for layout stability
 * and caret positioning, but only renders visually when Document.showEols is true.
 */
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
