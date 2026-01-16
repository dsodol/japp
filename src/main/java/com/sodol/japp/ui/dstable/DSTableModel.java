package com.sodol.japp.ui.dstable;


import java.util.List;

/**
 * Data model interface for DSTable.
 * Provides type-safe binding between table and data objects.
 *
 * @param <T> The type of data objects in the table
 */
public interface DSTableModel<T> {

    /**
     * Get all items in the model.
     */
    List<T> getItems();

    /**
     * Get value for a specific cell.
     * @param item The data object for the row
     * @param columnId The column id enum
     * @return The cell value (String, Boolean, Integer depending on column type)
     */
    Object getValue(T item, Enum<?> columnId);

    /**
     * Set value for a specific cell.
     * @param item The data object for the row
     * @param columnId The column id enum
     * @param value The new value
     */
    void setValue(T item, Enum<?> columnId, Object value);

    /**
     * Add a listener to be notified when data changes.
     * Default implementation does nothing.
     */
    default void addChangeListener(Runnable listener) {}

    /**
     * Check if a specific cell is editable.
     * Default returns true (column editability still applies).
     * Override to disable editing for specific rows.
     */
    default boolean isCellEditable(T item, Enum<?> columnId) {
        return true;
    }
}
