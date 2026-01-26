package com.sodol.japp.ui;

public interface IFontRefProvider {
    IFontRef getOrCreateFontRef(IFontRef src);
    IFontRef getOrCreateFontRef(String fontName, int height);
}
