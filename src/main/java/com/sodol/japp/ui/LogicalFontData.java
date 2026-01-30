package com.sodol.japp.ui;

import java.util.Objects;

public class LogicalFontData {

    protected String name;

    protected boolean isBold;
    protected boolean isItalic;
    protected boolean isUnderline;
    protected boolean isStrikethrough;

    protected int size;
    protected int color;
    protected int backgroundColor = -1;

    public LogicalFontData(LogicalFontData src) {
        this.name = src.getName();
        this.size = src.getSize();
        this.isBold = src.isBold();
        this.isItalic = src.isItalic();
        this.isUnderline = src.isUnderline();
        this.isStrikethrough = src.isStrikethrough();
        this.color = src.getColor();
        this.backgroundColor = src.getBackgroundColor();
    }

    public LogicalFontData(String name, int size) {
        this.name = name;
        this.size = size;
    }

    public LogicalFontData setName(String name) {
        this.name = name;
        return this;
    }

    public boolean isBold() {
        return isBold;
    }

    public LogicalFontData setBold(boolean bold) {
        isBold = bold;
        return this;
    }

    public boolean isItalic() {
        return isItalic;
    }

    public LogicalFontData setItalic(boolean italic) {
        isItalic = italic;
        return this;
    }

    public boolean isUnderline() {
        return isUnderline;
    }

    public LogicalFontData setUnderline(boolean underline) {
        isUnderline = underline;
        return this;
    }

    public boolean isStrikethrough() {
        return isStrikethrough;
    }

    public LogicalFontData setStrikethrough(boolean strikethrough) {
        isStrikethrough = strikethrough;
        return this;
    }

    public int getColor() {
        return color;
    }

    public LogicalFontData setColor(int color) {
        this.color = color;
        return this;
    }

    public int getBackgroundColor() {
        return backgroundColor;
    }

    public LogicalFontData setBackgroundColor(int backgroundColor) {
        this.backgroundColor = backgroundColor;
        return this;
    }

    public LogicalFontData setSize(int size) {
        this.size = size;
        return this;
    }

    public String getName() {
        return name;
    }

    public int getSize() {
        return size;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        LogicalFontData that = (LogicalFontData) o;
        return isBold == that.isBold && isItalic == that.isItalic && isUnderline == that.isUnderline
                && isStrikethrough == that.isStrikethrough
                && size == that.size && color == that.color && backgroundColor == that.backgroundColor
                && Objects.equals(name, that.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, isBold, isItalic, isUnderline, isStrikethrough, size, color, backgroundColor);
    }

    @Override
    public String toString() {
        return "LogicalFontData{" +
                "isBold=" + isBold +
                ", name='" + name + '\'' +
                ", isItalic=" + isItalic +
                ", isUnderline=" + isUnderline +
                ", isStrikethrough=" + isStrikethrough +
                ", size=" + size +
                ", color=" + color +
                ", backgroundColor=" + backgroundColor +
                '}';
    }
}
