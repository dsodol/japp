package com.sodol.japp.subapps.poc.literator.dom_batch_tree.old;

/**
 * A text segment with uniform styling within a formatted line.
 */
public class StyledRun {

    protected String text;
    protected SyntaxStyle style;

    public StyledRun(String text, SyntaxStyle style) {
        this.text = text;
        this.style = style;
    }

    public String getText() {
        return text;
    }

    public SyntaxStyle getStyle() {
        return style;
    }

    public int length() {
        return text != null ? text.length() : 0;
    }
}
