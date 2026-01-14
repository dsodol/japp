package com.sodol.japp.core.cfg;

/**
 * Marker interface for collection configs stored as JSON array.
 *
 * <h2>Usage</h2>
 * <p>Use {@code @DS_Key} on the key field in row class, and {@code @DS_Rows} on the Map field.
 *
 * <pre>{@code
 * // Row class — @DS_Key marks the key field
 * public class RecentFileRow implements DS_Cfg {
 *     @DS_ORM @DS_Key protected String path;
 *     @DS_ORM protected long timestamp;
 * }
 *
 * // Collection class — @DS_Rows marks the map and specifies row class
 * public class RecentFilesSettings implements DS_MultiRowCollection {
 *     @DS_Rows(RecentFileRow.class)
 *     private Map<String, RecentFileRow> rows = new LinkedHashMap<>();
 *
 *     public Map<String, RecentFileRow> getRows() { return rows; }
 * }
 * }</pre>
 *
 * <h2>Key Requirements</h2>
 * <p>The key field type must implement {@code equals()} and {@code hashCode()}.
 *
 * <h2>Storage Format</h2>
 * <p>JSON array: {@code [{...}, {...}, {...}]}
 * <p>Internal: {@code Map<KeyType, RowClass>} for O(1) lookup
 *
 * @see DS_Key Annotation to mark key field in row class
 * @see DS_Rows Annotation to mark collection field and specify row class
 */
public interface DS_MultiRowCollection extends DS_Cfg {
}
