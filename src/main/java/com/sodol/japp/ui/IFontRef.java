package com.sodol.japp.ui;

public interface IFontRef extends IFontStyle {

    String getName();

    int getHeight();

    int getAscent();

    int getDescent();

    int[] getCharacterPositions(String text);

    int getCharPairWidth(char first, char second);

    boolean isBold();

    boolean isItalic();

}
