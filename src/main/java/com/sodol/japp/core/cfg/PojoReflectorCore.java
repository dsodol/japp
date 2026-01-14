package com.sodol.japp.core.cfg;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Backend-agnostic reflection utilities for settings POJOs.
 *
 * <p>This class provides shared logic used by {@link AppCfgJson}. It handles:
 * <ul>
 *   <li>Field discovery ({@code @DS_ORM} annotated fields only)</li>
 *   <li>Interface type detection (SingleRow, MultiRow, Collection)</li>
 *   <li>Key field and collection field handling</li>
 *   <li>Nested POJO detection</li>
 * </ul>
 *
 * <p>Backend-specific concerns like type mapping (JSON nodes)
 * are handled by the backend class.
 */
public class PojoReflectorCore {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Represents a single protected field with backend-agnostic metadata.
     * For nested (flattened) fields, fieldPath contains the chain of fields to traverse.
     */
    public static class FieldInfoCore {
        public final Field field;           // The leaf field
        public final String fieldName;      // Java field name
        public final Class<?> type;         // Field type
        public final boolean isEnum;
        public final boolean isClass;       // True if field is Class<?> type
        public final Field[] fieldPath;     // Path from root for nested traversal

        public FieldInfoCore(Field field, String fieldName, Class<?> type, boolean isEnum, boolean isClass) {
            this(field, fieldName, type, isEnum, isClass, new Field[] { field });
        }

        public FieldInfoCore(Field field, String fieldName, Class<?> type, boolean isEnum, boolean isClass, Field[] fieldPath) {
            this.field = field;
            this.fieldName = fieldName;
            this.type = type;
            this.isEnum = isEnum;
            this.isClass = isClass;
            this.fieldPath = fieldPath;
        }
    }

    // =========================================================================
    // Field Discovery
    // =========================================================================

    /**
     * Get all @DS_ORM annotated fields from a POJO class.
     * Scans the class hierarchy up to Object.
     * Does NOT flatten nested POJOs — caller handles nesting.
     *
     * @param clazz The POJO class
     * @param pojo The POJO instance (needed for shouldFlatten decisions, may be null)
     * @return List of field metadata
     */
    public static List<FieldInfoCore> getFields(Class<?> clazz, DS_Cfg pojo) {
        List<FieldInfoCore> fields = new ArrayList<>();

        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.isAnnotationPresent(DS_ORM.class) && !Modifier.isStatic(field.getModifiers())) {
                    FieldInfoCore info = mapField(field);
                    if (info != null) {
                        fields.add(info);
                    }
                    // If info is null, it's a nested POJO or DS_Cfg — caller handles
                }
            }
        }

        return fields;
    }

    /**
     * Map a Java field to FieldInfoCore.
     * Returns null for nested POJOs and DS_Cfg (handled separately).
     */
    private static FieldInfoCore mapField(Field field) {
        Class<?> type = field.getType();
        String fieldName = field.getName();

        boolean isEnum = type.isEnum();
        boolean isClass = Class.class.isAssignableFrom(type);

        // Check if it's a supported type
        if (type.isPrimitive() ||
            type == String.class ||
            type == Integer.class || type == Long.class || type == Boolean.class || type == Double.class ||
            isEnum || isClass) {
            return new FieldInfoCore(field, fieldName, type, isEnum, isClass);
        }

        // Nested DS_Cfg — return null, caller handles
        if (DS_Cfg.class.isAssignableFrom(type)) {
            return null;
        }

        // Unsupported (arrays, collections, maps, plain POJOs)
        throw new IllegalArgumentException(
            "Unsupported field type: " + type.getName() + " for field: " + field.getName() +
            ". Nested objects must implement DS_Cfg."
        );
    }

    // =========================================================================
    // Nested DS_Cfg Detection
    // =========================================================================

    /**
     * Check if a type implements DS_Cfg.
     */
    public static boolean isNestedSettings(Class<?> type) {
        return DS_Cfg.class.isAssignableFrom(type) && type != DS_Cfg.class;
    }

    /**
     * Get all @DS_ORM annotated fields that are nested DS_Cfg.
     */
    public static List<Field> getNestedSettingsFields(Class<?> clazz) {
        List<Field> result = new ArrayList<>();
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.isAnnotationPresent(DS_ORM.class) && !Modifier.isStatic(field.getModifiers())) {
                    if (isNestedSettings(field.getType())) {
                        result.add(field);
                    }
                }
            }
        }
        return result;
    }

    // =========================================================================
    // Interface Detection
    // =========================================================================

    /**
     * Check if pojo implements DS_SingleRowCfg.
     */
    public static boolean isSingleRow(DS_Cfg pojo) {
        return pojo instanceof DS_SingleRowCfg;
    }

    /**
     * Check if pojo implements DS_SingleRecordFromMultiRow.
     */
    public static boolean isSingleRecordFromMultiRow(DS_Cfg pojo) {
        return pojo instanceof DS_SingleRecordFromMultiRow;
    }

    /**
     * Check if pojo implements DS_MultiRowCollection.
     */
    public static boolean isMultiRowCollection(DS_Cfg pojo) {
        return pojo instanceof DS_MultiRowCollection;
    }

    // =========================================================================
    // Key and Collection Handling
    // =========================================================================

    /**
     * Get the key field name for DS_SingleRecordFromMultiRow or DS_MultiRowCollection.
     * Returns null if pojo doesn't implement either interface.
     */
    public static String getKeyField(DS_Cfg pojo) {
        if (pojo instanceof DS_SingleRecordFromMultiRow srfmr) {
            return srfmr.getKeyField();
        }
        if (pojo instanceof DS_MultiRowCollection mrc) {
            return mrc.getKeyField();
        }
        return null;
    }

    /**
     * Get the collection field name for DS_MultiRowCollection.
     * Returns null if pojo doesn't implement DS_MultiRowCollection.
     */
    public static String getCollectionField(DS_Cfg pojo) {
        if (pojo instanceof DS_MultiRowCollection mrc) {
            return mrc.getCollectionField();
        }
        return null;
    }

    /**
     * Get the row class for DS_MultiRowCollection.
     * Returns null if pojo doesn't implement DS_MultiRowCollection.
     */
    public static Class<?> getRowClass(DS_Cfg pojo) {
        if (pojo instanceof DS_MultiRowCollection mrc) {
            return mrc.getRowClass();
        }
        return null;
    }

    // =========================================================================
    // Annotation-based Discovery
    // =========================================================================

    /**
     * Find the @DS_Key field name in a class.
     * Searches the class hierarchy for exactly one field with @DS_Key.
     *
     * @param clazz The class to search
     * @return The key field name
     * @throws IllegalStateException if no @DS_Key field or multiple @DS_Key fields found
     */
    public static String getKeyFieldFromAnnotation(Class<?> clazz) {
        String keyField = null;
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.isAnnotationPresent(DS_Key.class)) {
                    if (keyField != null) {
                        throw new IllegalStateException(
                            "Multiple @DS_Key fields in " + clazz.getName() + ": " + keyField + ", " + field.getName());
                    }
                    keyField = field.getName();
                }
            }
        }
        if (keyField == null) {
            throw new IllegalStateException("No @DS_Key field found in " + clazz.getName());
        }
        return keyField;
    }

    /**
     * Find the @DS_Rows field name in a class.
     * Searches the class hierarchy for exactly one field with @DS_Rows.
     *
     * @param clazz The class to search
     * @return The collection field name
     * @throws IllegalStateException if no @DS_Rows field or multiple @DS_Rows fields found
     */
    public static String getCollectionFieldFromAnnotation(Class<?> clazz) {
        String collectionField = null;
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.isAnnotationPresent(DS_Rows.class)) {
                    if (collectionField != null) {
                        throw new IllegalStateException(
                            "Multiple @DS_Rows fields in " + clazz.getName() + ": " + collectionField + ", " + field.getName());
                    }
                    collectionField = field.getName();
                }
            }
        }
        if (collectionField == null) {
            throw new IllegalStateException("No @DS_Rows field found in " + clazz.getName());
        }
        return collectionField;
    }

    /**
     * Get the row class from @DS_Rows annotation.
     *
     * @param clazz The class containing @DS_Rows field
     * @return The row class specified in @DS_Rows annotation
     * @throws IllegalStateException if no @DS_Rows field found
     */
    public static Class<?> getRowClassFromAnnotation(Class<?> clazz) {
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                DS_Rows annotation = field.getAnnotation(DS_Rows.class);
                if (annotation != null) {
                    return annotation.value();
                }
            }
        }
        throw new IllegalStateException("No @DS_Rows field found in " + clazz.getName());
    }

    // =========================================================================
    // Naming
    // =========================================================================

    /**
     * Generate storage key from class.
     * FQCN with dots replaced by underscores.
     * Used for both table names (SQLite) and file names (JSON).
     */
    public static String getStorageKey(Class<?> clazz) {
        return clazz.getName().replace('.', '_').replace('$', '_');
    }

    // =========================================================================
    // Field Access Utilities
    // =========================================================================

    /**
     * Get a @DS_ORM annotated field by name from a class (searches hierarchy).
     *
     * @param clazz The class to search
     * @param fieldName The field name
     * @return The field, or null if not found
     */
    public static Field getField(Class<?> clazz, String fieldName) {
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field field = c.getDeclaredField(fieldName);
                if (field.isAnnotationPresent(DS_ORM.class)) {
                    return field;
                }
            } catch (NoSuchFieldException ignored) {
                // Continue searching in superclass
            }
        }
        return null;
    }

    /**
     * Find a field in a class or its superclasses (any visibility).
     */
    public static Field findField(Class<?> clazz, String fieldName) throws NoSuchFieldException {
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                // Continue to superclass
            }
        }
        throw new NoSuchFieldException("Field '" + fieldName + "' not found in " + clazz.getName());
    }
}
