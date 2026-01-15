package com.sodol.japp.core;

/**
 * Identifies panels across all layouts.
 * Provides type safety - no string literals, compile-time typo checking.
 *
 * STAGING is a special panel representing the staging area (not visible).
 * Frames can return STAGING from getDefaultPanel() to be hidden on first run.
 */
public enum PanelName {
    LEFT_UPPER,
    LEFT_LOWER,
    CENTER_LEFT,
    CENTER_RIGHT,
    RIGHT_UPPER,
    RIGHT_LOWER,
    BOTTOM,
    STAGING;

    /**
     * Get fallback panel for refit when this panel doesn't exist in target layout.
     * @return Fallback panel in same region, or null if no fallback
     */
    public PanelName getFallback() {
        return switch (this) {
            case LEFT_LOWER -> LEFT_UPPER;
            case RIGHT_LOWER -> RIGHT_UPPER;
            case CENTER_RIGHT -> CENTER_LEFT;
            default -> null;
        };
    }
}
