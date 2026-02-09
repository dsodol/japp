package com.sodol.japp.ui;

public record FontStyle(
        String name, int size,
        boolean isBold, boolean isItalic, boolean isUnderline, boolean isStrikethrough
) {

    /**
     * Returns the value of a boolean font style field by enum key.
     * Supports BOLD, ITALIC, UNDERLINE, STRIKE.
     */
    public boolean getBooleanField(com.sodol.japp.dsml.core.cascading_text_style.CTS_Field_Enum field) {
        return switch (field) {
            case BOLD -> isBold;
            case ITALIC -> isItalic;
            case UNDERLINE -> isUnderline;
            case STRIKE -> isStrikethrough;
            default -> throw new IllegalArgumentException("Not a boolean font style field: " + field);
        };
    }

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
