package com.sodol.dscw.settings2;

/**
 * Base marker interface for all settings POJOs.
 * Implement DS_SingleRowSettings or DS_MultiRowSettings, not this directly.
 */
public interface DS_Settings {

    /**
     * Determines how nested POJO fields are stored.
     *
     * @param fieldName The protected field name containing a nested POJO
     * @return true = flatten into parent table with prefixed columns (default);
     *         false = not supported (throws IllegalArgumentException)
     */
    default boolean shouldFlatten(String fieldName) {
        return true;
    }
}
