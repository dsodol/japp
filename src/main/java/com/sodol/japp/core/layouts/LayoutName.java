package com.sodol.japp.core.layouts;

/**
 * Identifies available layouts.
 * Provides type safety and user-friendly display names.
 */
public enum LayoutName {
    EMPTY("Empty"),
    CENTER_LOG("Center + Log"),
    THREE_PANEL("Three Panel"),
    FIVE_PANEL("Five Panel"),
    SEVEN_PANEL("Seven Panel");

    private final String displayName;

    LayoutName(String displayName) {
        this.displayName = displayName;
    }

    /**
     * Get user-friendly display name for UI.
     */
    public String displayName() {
        return displayName;
    }
}
