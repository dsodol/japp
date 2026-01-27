package com.sodol.japp.ui;

import java.util.Objects;

public class LogicalFontData {

    protected String name;

    protected boolean isBold;
    protected boolean isItalic;

    protected int size;

    public LogicalFontData(LogicalFontData src) {
        this.name = src.getName();
        this.size = src.getSize();
        this.isBold = src.isBold();
        this.isItalic = src.isItalic();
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
        return isBold == that.isBold && isItalic == that.isItalic && size == that.size && Objects.equals(name, that.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, isBold, isItalic, size);
    }

    @Override
    public String toString() {
        return "LogicalFontData{" +
                "isBold=" + isBold +
                ", name='" + name + '\'' +
                ", isItalic=" + isItalic +
                ", size=" + size +
                '}';
    }
}
