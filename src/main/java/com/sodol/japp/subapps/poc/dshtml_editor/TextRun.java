package com.sodol.japp.subapps.poc.dshtml_editor;

/**
 * A run of text with consistent styling within a block.
 * Extracted from {@code <span>} elements, with bold/italic from wrapper tags.
 */
public class TextRun {
    public final String text;
    public final boolean bold;
    public final boolean italic;
    public final String cssClass;      // nullable - only if span has class attribute
    public final FontProps resolvedFont;

    public TextRun(String text, boolean bold, boolean italic, String cssClass, FontProps resolvedFont) {
        this.text = text;
        this.bold = bold;
        this.italic = italic;
        this.cssClass = cssClass;
        this.resolvedFont = resolvedFont;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append("TextRun[\"").append(text).append("\"");
        if (bold) sb.append(" bold");
        if (italic) sb.append(" italic");
        if (cssClass != null) sb.append(" class=").append(cssClass);
        sb.append(" font=").append(resolvedFont);
        sb.append("]");
        return sb.toString();
    }
}
