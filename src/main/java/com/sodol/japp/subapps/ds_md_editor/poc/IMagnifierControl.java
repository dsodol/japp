package com.sodol.japp.subapps.ds_md_editor.poc;

import com.sodol.japp.ui.LogicalFontData;

/**
 * Common interface for magnifier controls.
 * The control is fully self-contained - handles all drawing, capture, and metrics display internally.
 */
interface IMagnifierControl {

    /**
     * Sets the sample text to draw.
     */
    void setText(String text);

    /**
     * Sets the font data for rendering.
     */
    void setFontData(LogicalFontData fontData);

    /**
     * Sets the magnification level for the pixel grid.
     */
    void setMagnification(int mag);

    /**
     * Redraws the text region.
     */
    void drawText();

    /**
     * Captures the text region and displays magnified pixel grid.
     */
    void magnify();
}
