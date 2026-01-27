package com.sodol.japp.dsml;

import com.sodol.infra.windows.GDI32;
import com.sodol.japp.ui.IDrawingSurface;
import com.sodol.japp.ui.IFontRef;

public class CharGridBox {

    protected int index; // index in the line

    protected final char ch;

    protected int x;           // X position within line

    // note it is mutable: depends on the next char due to kerning
    protected int width;

    protected final IFontRef fontRef;

    CharGridBox(char ch, IFontRef fontRef) {
        this.ch = ch;
        this.fontRef = fontRef;
        //recalcWidth();
    }

/*
    public void render(IDrawingSurface canvas, int x, int y) {
        // Baseline alignment: offset based on ascent difference
        int drawY = y + (getLine().getAscent() - fontRef.getAscent());

        canvas.setFont(fontRef);
        canvas.setTextColor(GDI32.RGB(0, 0, 0));
        canvas.drawChar(x, drawY, ch);
    }
*/

    protected void calcWidthFromPair(char secondChar) {
        StringBuilder sb = new StringBuilder();
        sb.append(this.ch);
        sb.append(secondChar);
        String s = sb.toString();
        int[] widths = fontRef.getCharacterPositions(s);
        this.width = widths[0];
    }

    /*
        public boolean isLast() {
            return index == getLine().size() - 1;
        }

        private CharGridBox getNext() {
            return getLine().get(index + 1);
        }
    */
    protected void recalcWidth() {
/*
        if (isLast()) {
            calcWidthFromPair(',');
            return;
        }

        if (getNext().fontRef != this.fontRef) {
            calcWidthFromPair(',');
        }

        calcWidthFromPair(getNext().ch);
*/
    }


    public char getCh() {
        return ch;
    }

    public int getWidth() {
        return width;
    }

    public void setWidth(int width) {
        this.width = width;
    }

    public int getX() {
        return x;
    }

    public void setX(int x) {
        this.x = x;
    }

    public IFontRef getFontRef() {
        return fontRef;
    }

    public int getIndex() {
        return index;
    }
} // CharGridBox
