package com.sodol.dscw.settings2;

/**
 * Interface for loading/saving a single record from a multi-row table by composite key.
 *
 * <p>Use when multiple independent settings objects are stored in one table,
 * each identified by a composite key. The caller sets the key fields before loading.
 *
 * <h2>Example</h2>
 * <pre>{@code
 * public class FrameSettings implements DS_SingleRecordFromMultiRow {
 *     protected String frameClass;  // key field
 *     protected String frameId;     // key field
 *     protected int width = 800;
 *     protected int height = 600;
 *
 *     @Override
 *     public String[] getKeyFields() {
 *         return new String[] {"frameClass", "frameId"};
 *     }
 * }
 *
 * // Usage
 * FrameSettings fs = new FrameSettings();
 * fs.frameClass = "TerminalFrame";
 * fs.frameId = "main";
 * AppSettings2.load(fs);  // SELECT ... WHERE frameClass=? AND frameId=?
 * }</pre>
 *
 * <h2>Table Schema</h2>
 * <p>Table has composite primary key on the key fields:
 * <pre>
 * PRIMARY KEY (frameClass, frameId)
 * </pre>
 *
 * <h2>Behavior</h2>
 * <ul>
 *   <li><b>Load:</b> SELECT by key fields. If not found, insert with current values.</li>
 *   <li><b>Save:</b> INSERT OR REPLACE (upsert) by key fields.</li>
 * </ul>
 *
 * @see DS_SingleRowSettings for single-row tables (id = 1)
 * @see DS_MultiRowCollection for loading entire table as collection
 */
public interface DS_SingleRecordFromMultiRow extends DS_Settings {

    /**
     * Returns the names of fields that form the composite primary key.
     * These fields must exist as protected fields in the POJO.
     *
     * @return Array of field names (e.g., {"frameClass", "frameId"})
     */
    String[] getKeyFields();
}
