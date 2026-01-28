package com.sodol.japp.ui;

public interface IFontRef extends IFontStyle {

    String getName();

    int getHeight();

    int getAscent();

    int getDescent();

    int[] getCharacterPositions(String text);

    boolean isBold();

    boolean isItalic();

}
