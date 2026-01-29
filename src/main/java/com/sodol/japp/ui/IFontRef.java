package com.sodol.japp.ui;

public interface IFontRef extends IFontStyle {

    String getName();

    // ========================================================================
    // Explicit metrics (all in pixels)
    // ========================================================================

    /**
     * Distance from baseline to top of character cell (includes internal leading).
     */
    int getAscent();

    /**
     * Distance from baseline to bottom of character cell.
     */
    int getDescent();

    /**
     * Internal leading (space above character body within cell height).
     * GDI: tmInternalLeading. DirectWrite: lineGap × ratio.
     */
    int getLineGap();

    /**
     * Character body height: ascent + descent - lineGap.
     * This is the "em height" - the actual character drawing area.
     * GDI: created with negative height. DirectWrite: fontSize in DIPs.
     */
    int getCharacterBodyHeight();

    /**
     * Full line slot height: ascent + descent (includes lineGap).
     * GDI: tmHeight. DirectWrite: lineHeight from line metrics.
     */
    int getCellHeight();

    // ========================================================================
    // Text measurement
    // ========================================================================

    int[] getCharacterPositions(String text);

    int getCharPairWidth(char first, char second);

    int getTextWidth(String s);

    // ========================================================================
    // Style
    // ========================================================================

    boolean isBold();

    boolean isItalic();

    int getColor();

    LogicalFontData getTargetLogicalFontData();

}
