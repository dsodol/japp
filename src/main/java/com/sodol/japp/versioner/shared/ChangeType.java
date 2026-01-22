package com.sodol.japp.versioner.shared;

/**
 * Types of changes that can be notified via long-poll.
 */
public enum ChangeType {
    ROOTS;

    /**
     * Wire format value (lowercase).
     */
    public String value() {
        return name().toLowerCase();
    }

    /**
     * Parse from wire format.
     */
    public static ChangeType fromValue(String value) {
        return valueOf(value.toUpperCase());
    }
}
