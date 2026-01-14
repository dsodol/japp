package com.sodol.japp.core.cfg;

/**
 * Interface for loading/saving a single record from shared storage by key.
 *
 * <p>Use when multiple independent config objects are stored in one JSON file,
 * each identified by a unique key. Mark the key field with {@code @DS_Key}.
 *
 * <h2>Example</h2>
 * <pre>{@code
 * public class FrameSettings implements DS_SingleRecordFromMultiRow {
 *     @DS_ORM @DS_Key protected String frameId;
 *     @DS_ORM protected int width = 800;
 *     @DS_ORM protected int height = 600;
 * }
 *
 * // Usage
 * FrameSettings fs = new FrameSettings();
 * fs.frameId = "main";
 * AppCfgJson.load(fs);  // loads record with key "main"
 * }</pre>
 *
 * <h2>Storage Format</h2>
 * <p>JSON object keyed by key field value:
 * <pre>
 * { "main": { "frameId": "main", "width": 800, "height": 600 },
 *   "secondary": { "frameId": "secondary", "width": 400, "height": 300 } }
 * </pre>
 *
 * <h2>Behavior</h2>
 * <ul>
 *   <li><b>Load:</b> Lookup by key. If not found, use POJO defaults.</li>
 *   <li><b>Save:</b> Upsert by key (merge with existing file).</li>
 * </ul>
 *
 * @see DS_Key Annotation to mark key field
 * @see DS_SingleRowCfg for single-record configs
 * @see DS_MultiRowCollection for loading entire collection
 */
public interface DS_SingleRecordFromMultiRow extends DS_Cfg {

    /**
     * Returns the key field name from {@code @DS_Key} annotation.
     */
    default String getKeyField() {
        return PojoReflectorCore.getKeyFieldFromAnnotation(this.getClass());
    }
}
