package com.sodol.dscw.settings2;

/**
 * Marker interface for row classes in a DS_MultiRowCollection.
 * Row structure is defined by protected fields.
 *
 * <p>Row classes define the table schema — their protected fields become columns.
 * The collection class (DS_MultiRowCollection) holds the list and controls key construction.
 *
 * <p>Example:
 * <pre>{@code
 * public class PinnedFrameRow implements DS_SettingsCollectionRow {
 *     protected FrameId frameId;  // Key — flattened
 *     protected String panel = "";
 *     protected int tabIndex = 0;
 *
 *     @Override
 *     public boolean shouldFlatten(String fieldName) {
 *         return "frameId".equals(fieldName);
 *     }
 * }
 * }</pre>
 *
 * @see DS_MultiRowCollection Collection class that holds rows
 */
public interface DS_SettingsCollectionRow extends DS_Settings {
}
