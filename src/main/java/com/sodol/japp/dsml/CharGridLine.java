package com.sodol.japp.dsml;

import com.sodol.japp.ui.IFontRef;

import java.util.ArrayList;

public class CharGridLine extends ArrayList<CharGridBox> {

    boolean isComplete;

    protected int height;
    protected int ascent;

    public int getAscent() {
        return ascent;
    }

    public int getHeight() {
        return height;
    }

    public CharGridBox addBox(char ch, IFontRef fontRef) {
        CharGridBox box = new CharGridBox(ch, fontRef);
        this.add(box);
        box.recalcWidth();
        if (this.size() > 1) {
            CharGridBox prev = this.get(this.size() - 2);
            prev.recalcWidth();
        }
        return box;
    }

    public void complete() {
        for (int i = 0; i < size(); i++) {
            CharGridBox box = get(i);
            if (box.getFontRef().getAscent() > ascent) {
                ascent = box.getFontRef().getAscent();
            }
            if (box.getFontRef().getCellHeight() > getHeight()) {
                height = box.getFontRef().getCellHeight();
            }
            if (i > 0) {
                box.x = get(i - 1).x + get(i - 1).width;
            }
        }
        isComplete = true;
    }

    public int getWidth() {

        if (!isComplete) {
            complete();
        }

        if (size() == 0) {
            return 0;
        }

        return getLast().x + getLast().getWidth();
    }

} // Line
