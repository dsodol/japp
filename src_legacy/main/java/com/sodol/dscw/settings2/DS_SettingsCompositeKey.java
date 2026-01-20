package com.sodol.dscw.settings2;

import java.util.Map;

/**
 * Base class for immutable composite keys used in settings tables.
 *
 * <h2>Purpose</h2>
 * <p>Eliminates boilerplate for composite keys that are flattened into multiple
 * database columns. The ORM detects fields of this type and constructs them
 * automatically using the Map constructor.
 *
 * <h2>Contract</h2>
 * <p>Subclasses must provide two constructors:
 * <ol>
 *   <li><b>Application constructor</b> - typed parameters for normal use</li>
 *   <li><b>ORM constructor</b> - {@code Map<String, Object>} for database reconstruction</li>
 * </ol>
 *
 * <h2>Example</h2>
 * <pre>{@code
 * public class FrameId extends DS_SettingsCompositeKey {
 *     protected final Class<?> subappClass;
 *     protected final Class<?> frameClass;
 *     protected final String suffix;
 *
 *     // ORM constructor - receives field values with prefix stripped
 *     public FrameId(Map<String, Object> values) {
 *         super(values);
 *         this.subappClass = loadClass((String) values.get("subappClass"));
 *         this.frameClass = loadClass((String) values.get("frameClass"));
 *         this.suffix = (String) values.get("suffix");
 *     }
 *
 *     // Application constructor
 *     public FrameId(Class<?> subappClass, Class<?> frameClass, String suffix) {
 *         super();
 *         this.subappClass = subappClass;
 *         this.frameClass = frameClass;
 *         this.suffix = suffix;
 *     }
 * }
 * }</pre>
 *
 * <h2>ORM Behavior</h2>
 * <p>When the ORM encounters a flattened field of this type:
 * <ol>
 *   <li>Reads columns with the field's prefix (e.g., {@code frameId_subappClass})</li>
 *   <li>Strips prefix to get field names (e.g., {@code subappClass})</li>
 *   <li>Builds a Map of field name to value</li>
 *   <li>Invokes the Map constructor</li>
 *   <li>Sets the constructed object on the row</li>
 * </ol>
 *
 * @see DS_MultiRowCollection for collections with composite keys
 * @see DS_Settings#shouldFlatten(String) for flattening control
 */
public abstract class DS_SettingsCompositeKey {

    /**
     * ORM constructor.
     *
     * <p>Subclasses must call {@code super(values)} and parse field values from
     * the map. Map keys are field names with column prefix stripped.
     *
     * @param values Map of field name to database value
     */
    protected DS_SettingsCompositeKey(Map<String, Object> values) {
        // Contract established. Subclass parses values.
    }

    /**
     * Default constructor for application-side construction.
     */
    protected DS_SettingsCompositeKey() {
    }

    /**
     * Utility: load a Class from its fully qualified name.
     *
     * @param fqcn Fully qualified class name
     * @return The Class object, or null if fqcn is null/empty
     * @throws IllegalArgumentException if the class is not found
     */
    protected static Class<?> loadClass(String fqcn) {
        if (fqcn == null || fqcn.isEmpty()) {
            return null;
        }
        try {
            return Class.forName(fqcn);
        } catch (ClassNotFoundException e) {
            throw new IllegalArgumentException("Unknown class: " + fqcn, e);
        }
    }

    /**
     * Utility: load an Enum constant from its name.
     *
     * @param enumClass The enum class
     * @param name The constant name
     * @return The enum constant, or null if name is null/empty
     * @throws IllegalArgumentException if the constant is not found
     */
    protected static <E extends Enum<E>> E loadEnum(Class<E> enumClass, String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        return Enum.valueOf(enumClass, name);
    }
}
