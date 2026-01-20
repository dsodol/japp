package com.sodol.dscw.settings2;

/**
 * Interface for loading/saving an entire table as a collection.
 *
 * <h2>Row + Collection Pattern</h2>
 * <p>Use two separate classes: a <b>Row class</b> that defines the table structure,
 * and a <b>Collection class</b> that holds the list and implements this interface.
 *
 * <pre>{@code
 * // Row class — defines table structure
 * public class RecentFileRow implements DS_Settings {
 *     @DS_ORM protected String path;
 *     @DS_ORM protected long timestamp;
 *
 *     public String getPath() { return path; }
 *     public long getTimestamp() { return timestamp; }
 * }
 *
 * // Collection class — holds list
 * public class RecentFilesSettings implements DS_MultiRowCollection {
 *     private List<RecentFileRow> rows = new ArrayList<>();
 *
 *     @Override public Class<?> getRowClass() { return RecentFileRow.class; }
 *     @Override public String[] getKeyFields() { return new String[] {"path"}; }
 *     @Override public String getCollectionField() { return "rows"; }
 *
 *     public List<RecentFileRow> getRows() { return rows; }
 *     public void setRows(List<RecentFileRow> rows) { this.rows = rows; }
 * }
 * }</pre>
 *
 * <h2>Composite Keys</h2>
 * <p>When a key field's type extends {@link DS_SettingsCompositeKey}, the ORM
 * automatically constructs it using the Map constructor. No manual key
 * construction is needed.
 *
 * <h2>Behavior</h2>
 * <ul>
 *   <li><b>Load:</b> SELECT all rows; for each: create row instance,
 *       construct composite keys automatically, set fields, add to collection</li>
 *   <li><b>Save:</b> DELETE all rows, INSERT each item from collection</li>
 * </ul>
 *
 * @see DS_SettingsCompositeKey for automatic composite key construction
 * @see DS_SettingsCollectionRow Row class interface
 * @see DS_SingleRowSettings for single-row tables
 * @see DS_SingleRecordFromMultiRow for single record by composite key
 */
public interface DS_MultiRowCollection extends DS_Settings {

    /**
     * Returns the row class that defines the table structure.
     * {@code @DS_ORM} fields of this class become table columns.
     *
     * <p>Default returns {@code this.getClass()} for backwards compatibility,
     * but the preferred pattern is to use a separate Row class and override this method.
     *
     * @return Row class (e.g., {@code RecentFileRow.class})
     */
    default Class<?> getRowClass() {
        return this.getClass();
    }

    /**
     * Returns the names of fields used for ordering and uniqueness.
     * These form the primary key of the table.
     *
     * <p>If a key field's type extends {@link DS_SettingsCompositeKey}, it will
     * be flattened and constructed automatically by the ORM. For example,
     * {@code "frameId"} expands to columns {@code frameId_subappClass},
     * {@code frameId_frameClass}, {@code frameId_suffix}.
     *
     * @return Array of field names (e.g., {"frameId"} or {"path"})
     */
    String[] getKeyFields();

    /**
     * Returns the name of the private field that holds the collection.
     * This field should be of type List and is not persisted as a column.
     *
     * @return Field name (e.g., "rows")
     */
    String getCollectionField();
}
