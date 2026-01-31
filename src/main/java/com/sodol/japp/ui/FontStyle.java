package com.sodol.japp.ui;

public record FontStyle(
        String name, int size,
        boolean isBold, boolean isItalic, boolean isUnderline, boolean isStrikethrough
) {

    public FontStyle() {
        this("Segoe UI", 12);
    }

    /**
     * Most common: just name + size, everything else defaults.
     */
    public FontStyle(String name, int size) {
        this(name, size, false, false, false, false);
    }

    /**
     * Name + size + bold (headings, toolbar).
     */
    public FontStyle(String name, int size, boolean isBold) {
        this(name, size, isBold, false, false, false);
    }
}
