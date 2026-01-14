package com.sodol.japp.core.cfg;

/**
 * Interface for loading/saving an entire collection as a JSON array.
 *
 * <h2>Row + Collection Pattern</h2>
 * <p>Use two separate classes: a <b>Row class</b> with {@code @DS_Key} on the key field,
 * and a <b>Collection class</b> with {@code @DS_Rows} on the Map field.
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
 * Common key types: String, Integer, Long, or custom key objects.
 *
 * <h2>Storage Format</h2>
 * <p>JSON array: {@code [{...}, {...}, {...}]}
 * <p>Internal: {@code Map<KeyType, RowClass>} for O(1) lookup
 *
 * <h2>Behavior</h2>
 * <ul>
 *   <li><b>Load:</b> Read JSON array, create row instances, extract key, put in Map</li>
 *   <li><b>Save:</b> Write Map values as JSON array</li>
 * </ul>
 *
 * @see DS_Key Annotation to mark key field in row class
 * @see DS_Rows Annotation to mark collection field
 * @see DS_SingleRowCfg for single-record configs
 * @see DS_SingleRecordFromMultiRow for single record from shared storage
 */
public interface DS_MultiRowCollection extends DS_Cfg {

    /**
     * Returns the row class from {@code @DS_Rows} annotation.
     */
    default Class<?> getRowClass() {
        return PojoReflectorCore.getRowClassFromAnnotation(this.getClass());
    }

    /**
     * Returns the key field name from {@code @DS_Key} annotation in row class.
     */
    default String getKeyField() {
        return PojoReflectorCore.getKeyFieldFromAnnotation(getRowClass());
    }

    /**
     * Returns the collection field name from {@code @DS_Rows} annotation.
     */
    default String getCollectionField() {
        return PojoReflectorCore.getCollectionFieldFromAnnotation(this.getClass());
    }
}
