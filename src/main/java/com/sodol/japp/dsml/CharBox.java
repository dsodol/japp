package com.sodol.japp.dsml;

import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

public class CharBox {

    final SoftPar.SubTextRun subTextRun;

    final char ch;
    int x;           // X position within line
    // note it is mutable: depends on the next char due to kerning
    int width;

    int charIndex;

    CharBox prev;
    CharBox next;

    int yOffset;
    int backgroundColor = -1;

    final IFontRef fontRef;

    public CharBox(SoftPar.SubTextRun subTextRun, char ch, IFontRef fontRef) {
        this.subTextRun = subTextRun;
        this.ch = ch;
        this.fontRef = fontRef;
    }

    public int getBaselineShift() { return 0; }

    public void setNext(CharBox nextBox) {
        this.next = nextBox;
        nextBox.prev = this;
        calcWidthFromPair(nextBox.ch);
    }

    protected void calcWidthFromPair(char secondChar) {
        this.width = fontRef.getCharPairWidth(this.ch, secondChar);
    }

    public void render(IDrawingSurface canvas, int x, int y) {
        int drawY = y + yOffset;
        if (backgroundColor >= 0) {
            canvas.fillRect(x, drawY, width, fontRef.getCellHeight(), backgroundColor);
        }
        canvas.drawChar(x, drawY, ch, fontRef.getColor(), fontRef);
    }

    public IFontRef getFontRef() {
        return fontRef;
    }
}
