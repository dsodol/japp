package com.sodol.japp.subapps.poc.literator.dom_batch_tree.old;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.widgets.Display;

/**
 * Color and font configuration for DOM source syntax highlighting.
 */
public class SyntaxStyles {

    protected Color tagColor;
    protected Color attrNameColor;
    protected Color attrValueColor;
    protected Color textColor;
    protected Color lineNumberColor;
    protected Color backgroundColor;
    protected Color gutterColor;
    protected Color gridColor;
    protected Font font;

    /**
     * Creates default syntax styles for the given display.
     * Caller is responsible for disposing these resources.
     */
    public static SyntaxStyles createDefault(Display display) {
        SyntaxStyles styles = new SyntaxStyles();
        styles.tagColor = new Color(display, 0, 0, 180);         // Blue
        styles.attrNameColor = new Color(display, 128, 0, 128);  // Purple
        styles.attrValueColor = new Color(display, 0, 128, 0);   // Green
        styles.textColor = new Color(display, 0, 0, 0);          // Black
        styles.lineNumberColor = new Color(display, 128, 128, 128); // Gray
        styles.backgroundColor = new Color(display, 255, 255, 255); // White
        styles.gutterColor = new Color(display, 245, 245, 245);     // Light gray
        styles.gridColor = new Color(display, 220, 220, 220);        // Grid grey
        styles.font = new Font(display, "Consolas", 10, SWT.NORMAL);
        return styles;
    }

    public Color getColor(SyntaxStyle style) {
        switch (style) {
            case TAG: return tagColor;
            case ATTR_NAME: return attrNameColor;
            case ATTR_VALUE: return attrValueColor;
            case TEXT: return textColor;
            default: return textColor;
        }
    }

    public Color getTagColor() {
        return tagColor;
    }

    public Color getAttrNameColor() {
        return attrNameColor;
    }

    public Color getAttrValueColor() {
        return attrValueColor;
    }

    public Color getTextColor() {
        return textColor;
    }

    public Color getLineNumberColor() {
        return lineNumberColor;
    }

    public Color getBackgroundColor() {
        return backgroundColor;
    }

    public Color getGutterColor() {
        return gutterColor;
    }

    public Color getGridColor() {
        return gridColor;
    }

    public Font getFont() {
        return font;
    }

    public void dispose() {
        if (tagColor != null && !tagColor.isDisposed()) tagColor.dispose();
        if (attrNameColor != null && !attrNameColor.isDisposed()) attrNameColor.dispose();
        if (attrValueColor != null && !attrValueColor.isDisposed()) attrValueColor.dispose();
        if (textColor != null && !textColor.isDisposed()) textColor.dispose();
        if (lineNumberColor != null && !lineNumberColor.isDisposed()) lineNumberColor.dispose();
        if (backgroundColor != null && !backgroundColor.isDisposed()) backgroundColor.dispose();
        if (gutterColor != null && !gutterColor.isDisposed()) gutterColor.dispose();
        if (gridColor != null && !gridColor.isDisposed()) gridColor.dispose();
        if (font != null && !font.isDisposed()) font.dispose();
    }
}
