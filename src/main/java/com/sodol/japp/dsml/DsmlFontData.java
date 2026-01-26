package com.sodol.japp.dsml;

import com.sodol.japp.ui.IFontRef;

public class DsmlFontData implements IFontRef {

    protected String name;

    protected boolean isBold;
    protected boolean isItalic;

    protected int height;

    public DsmlFontData(IFontRef src) {
        this.name = src.getName();
        this.height = src.getHeight();
        this.isBold = src.isBold();
        this.isItalic = src.isItalic();
    }

    public DsmlFontData(String name, int height) {
        this.name = name;
        this.height = height;
    }

    @Override
    public int getAscent() {
        return 0;
    }

    @Override
    public int[] getCharacterPositions(String text) {
        return new int[0];
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public String getName() {
        return name;
    }

    public DsmlFontData setName(String name) {
        this.name = name;
        return this;
    }

    public boolean isBold() {
        return isBold;
    }

    public DsmlFontData setBold(boolean bold) {
        isBold = bold;
        return this;
    }

    public boolean isItalic() {
        return isItalic;
    }

    public DsmlFontData setItalic(boolean italic) {
        isItalic = italic;
        return this;
    }

    public DsmlFontData setHeight(int height) {
        this.height = height;
        return this;
    }
}
