package com.sodol.japp.ui;

public interface IFontRefProvider {
    IFontRef getOrCreateFontRef(LogicalFontData logicalFontData);
    IFontRef getOrCreateFontRef(String fontName, int height);
}
