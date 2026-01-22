package com.sodol.win_gui.core;

import java.util.Objects;

/**
 * Immutable value object describing font parameters.
 * No native resources - just data.
 */
public final class FontData {

    private final String name;
    private final int size;
    private final int weight;
    private final boolean italic;
    private final boolean underline;
    private final boolean strikeout;

    public FontData(String name, int size, int weight, boolean italic, boolean underline, boolean strikeout) {
        this.name = name;
        this.size = size;
        this.weight = weight;
        this.italic = italic;
        this.underline = underline;
        this.strikeout = strikeout;
    }

    /**
     * Simple constructor for common case: name, size, normal weight, no styles.
     */
    public FontData(String name, int size) {
        this(name, size, 400, false, false, false);
    }

    // ============ Getters ============

    public String name() { return name; }
    public int size() { return size; }
    public int weight() { return weight; }
    public boolean italic() { return italic; }
    public boolean underline() { return underline; }
    public boolean strikeout() { return strikeout; }

    // ============ Fluent builders for partial changes ============

    public FontData withName(String newName) {
        return new FontData(newName, size, weight, italic, underline, strikeout);
    }

    public FontData withSize(int newSize) {
        return new FontData(name, newSize, weight, italic, underline, strikeout);
    }

    public FontData withWeight(int newWeight) {
        return new FontData(name, size, newWeight, italic, underline, strikeout);
    }

    public FontData withBold() {
        return withWeight(700);
    }

    public FontData withNormal() {
        return withWeight(400);
    }

    public FontData withItalic(boolean newItalic) {
        return new FontData(name, size, weight, newItalic, underline, strikeout);
    }

    public FontData withUnderline(boolean newUnderline) {
        return new FontData(name, size, weight, italic, newUnderline, strikeout);
    }

    public FontData withStrikeout(boolean newStrikeout) {
        return new FontData(name, size, weight, italic, underline, newStrikeout);
    }

    // ============ Equality ============

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FontData fontData = (FontData) o;
        return size == fontData.size &&
               weight == fontData.weight &&
               italic == fontData.italic &&
               underline == fontData.underline &&
               strikeout == fontData.strikeout &&
               Objects.equals(name, fontData.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, size, weight, italic, underline, strikeout);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(name).append(" ").append(size).append("pt");
        if (weight == 700) sb.append(" bold");
        else if (weight != 400) sb.append(" w").append(weight);
        if (italic) sb.append(" italic");
        if (underline) sb.append(" underline");
        if (strikeout) sb.append(" strikeout");
        return sb.toString();
    }
}
