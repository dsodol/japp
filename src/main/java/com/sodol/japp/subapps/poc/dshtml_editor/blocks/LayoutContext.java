package com.sodol.japp.subapps.poc.dshtml_editor.blocks;

import com.sodol.japp.subapps.poc.dshtml_editor.FontProps;
import com.sodol.japp.subapps.poc.dshtml_editor.MeasuredChar;
import com.sodol.japp.subapps.poc.dshtml_editor.TextMeasurer;
import com.sodol.japp.subapps.poc.dshtml_editor.WordWrapper;

import java.util.List;

/**
 * Context passed through the block tree during layout.
 *
 * <p>Wraps TextMeasurer and WordWrapper, tracks available width,
 * and provides factory methods for modified contexts.
 *
 * <p>Note: Block border settings are now on DocumentBlock, not here.
 * Blocks query their parent chain for border settings.
 */
public class LayoutContext {

    private final TextMeasurer measurer;
    private final WordWrapper wrapper;
    private final int availableWidth;
    private final int marginLeft;
    private final int marginTop;
    private final FontProps defaultFont;

    public LayoutContext(TextMeasurer measurer, WordWrapper wrapper,
                         int availableWidth, FontProps defaultFont) {
        this(measurer, wrapper, availableWidth, 20, 20, defaultFont);
    }

    private LayoutContext(TextMeasurer measurer, WordWrapper wrapper,
                          int availableWidth, int marginLeft, int marginTop,
                          FontProps defaultFont) {
        this.measurer = measurer;
        this.wrapper = wrapper;
        this.availableWidth = availableWidth;
        this.marginLeft = marginLeft;
        this.marginTop = marginTop;
        this.defaultFont = defaultFont;
    }

    /**
     * Create new context with different available width.
     */
    public LayoutContext withWidth(int newWidth) {
        return new LayoutContext(measurer, wrapper, newWidth, marginLeft, marginTop, defaultFont);
    }

    /**
     * Get available width for layout.
     */
    public int getAvailableWidth() {
        return availableWidth;
    }

    /**
     * Get left margin.
     */
    public int getMarginLeft() {
        return marginLeft;
    }

    /**
     * Get top margin.
     */
    public int getMarginTop() {
        return marginTop;
    }

    /**
     * Get word wrapper.
     */
    public WordWrapper getWrapper() {
        return wrapper;
    }

    /**
     * Get default font.
     */
    public FontProps getDefaultFont() {
        return defaultFont;
    }

    /**
     * Measure text with specified font and style.
     *
     * @param text   text to measure
     * @param font   font properties (null uses default)
     * @param bold   bold flag
     * @param italic italic flag
     * @return list of measured characters
     */
    public List<MeasuredChar> measureText(String text, FontProps font, boolean bold, boolean italic) {
        FontProps actualFont = font != null ? font : defaultFont;
        return measurer.measureText(text, actualFont, bold, italic);
    }
}
