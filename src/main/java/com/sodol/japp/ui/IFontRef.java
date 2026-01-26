package com.sodol.japp.ui;

public interface IFontRef extends IFontStyle {

    int getAscent();

    int[] getCharacterPositions(String text);

    int getHeight();

    String getName();

    public boolean isBold();

    public boolean isItalic();

}
