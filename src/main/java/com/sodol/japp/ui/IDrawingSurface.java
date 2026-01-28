package com.sodol.japp.ui;

import org.eclipse.swt.graphics.GC;

/**
 * Abstraction for a 2D drawing surface.
 * Implementations may use GDI, Direct2D, or other backends.
 */
public interface IDrawingSurface {

    // ========================================================================
    // Font management
    // ========================================================================

    IFontRef getOrCreateFontRef(LogicalFontData logicalFontData);

    IFontRef getOrCreateFontRef(String fontName, int height);

    // ========================================================================
    // Drawing operations
    // ========================================================================

    void fillBackground(int colorRef);

    void fillRect(int x, int y, int width, int height, int colorRef);

    void drawLine(int x1, int y1, int x2, int y2, int colorRef);

    void drawRect(int x, int y, int width, int height, int lineWidth, int colorRef);

    void drawChar(int x, int y, char c, int colorRef, IFontRef fontRef);

    void drawText(int x, int y, String s, int colorRef, IFontRef fontRef);

    // ========================================================================
    // Canvas dimensions and scroll
    // ========================================================================

    int getPhysicalWidth();

    int getPhysicalHeight();

    int getScrollX();

    int getScrollY();


}
