package com.sodol.japp.ui;

/**
 * Abstraction for a 2D drawing surface.
 * Implementations may use GDI, Direct2D, or other backends.
 */
public interface IDrawingSurface2 {

    // ========================================================================
    // Font management
    // ========================================================================

    IFontRef getOrCreateFontRef(LogicalFontData logicalFontData);

    IFontRef getOrCreateFontRef(String fontName, int height);

    void setFont(IFontRef font);

    IFontRef getDefaultFont();

    // ========================================================================
    // Colors
    // ========================================================================

    void setBackgroundColor(int r, int g, int b);

    void setFillColor(int r, int g, int b);

    void setLineColor(int r, int g, int b);

    void setTextColor(int r, int g, int b);

    void setTextColor(int colorRef);

    // ========================================================================
    // Drawing operations
    // ========================================================================

    void fillBackground();

    void fillRect(int x, int y, int width, int height);

    void fillRect(int x, int y, int width, int height, int colorRef);

    void drawLine(int x1, int y1, int x2, int y2);

    void drawLine(int x1, int y1, int x2, int y2, int colorRef);

    void drawChar(int x, int y, char c);

    void drawChar(int x, int y, char c, int colorRef);

    void drawText(int x, int y, String s);

    void drawText(int x, int y, String s, int colorRef);

    // ========================================================================
    // Text measurement (uses current font)
    // ========================================================================

    int getTextWidth(String s);

    int getCharWidth(char c);

    int getTextHeight();

    // ========================================================================
    // Canvas dimensions and scroll
    // ========================================================================

    int getCanvasWidth();

    int getCanvasHeight();

    int getPhysicalWidth();

    int getPhysicalHeight();

    int getScrollX();

    int getScrollY();

    // ========================================================================
    // Resource management
    // ========================================================================

    void dispose();
}
