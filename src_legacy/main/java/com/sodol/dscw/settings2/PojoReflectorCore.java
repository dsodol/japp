package com.sodol.dscw.settings2;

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
 * <p>This class provides shared logic used by both {@link AppSettings2} (SQLite)
 * and {@link AppSettingsJson} (JSON). It handles:
 * <ul>
 *   <li>Field discovery ({@code @DS_ORM} annotated fields only)</li>
 *   <li>Interface type detection (SingleRow, MultiRow, Collection)</li>
 *   <li>Key field and collection field handling</li>
 *   <li>Nested POJO detection</li>
 * </ul>
 *
 * <p>Backend-specific concerns like type mapping (SQLite types, JSON nodes)
 * are handled by the respective backend classes.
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
    public static List<FieldInfoCore> getFields(Class<?> clazz, DS_Settings pojo) {
        List<FieldInfoCore> fields = new ArrayList<>();

        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.isAnnotationPresent(DS_ORM.class) && !Modifier.isStatic(field.getModifiers())) {
                    FieldInfoCore info = mapField(field);
                    if (info != null) {
                        fields.add(info);
                    }
                    // If info is null, it's a nested POJO or DS_Settings — caller handles
                }
            }
        }

        return fields;
    }

    /**
     * Map a Java field to FieldInfoCore.
     * Returns null for nested POJOs and DS_Settings (handled separately).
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

        // Nested POJO or DS_Settings — return null, caller handles
        if (isNestedPojo(type) || DS_Settings.class.isAssignableFrom(type)) {
            return null;
        }

        // Unsupported (arrays, collections, maps)
        throw new IllegalArgumentException(
            "Unsupported field type: " + type.getName() + " for field: " + field.getName()
        );
    }

    // =========================================================================
    // Nested POJO Detection
    // =========================================================================

    /**
     * Check if a type is a nested POJO (not a primitive, wrapper, String, enum, or DS_Settings).
     * DS_Settings fields are handled separately via getNestedSettingsFields().
     */
    public static boolean isNestedPojo(Class<?> type) {
        if (type.isPrimitive()) return false;
        if (type == String.class) return false;
        if (type == Integer.class || type == Long.class || type == Boolean.class || type == Double.class) return false;
        if (type.isEnum()) return false;
        if (type.isArray()) return false;
        if (Collection.class.isAssignableFrom(type)) return false;
        if (Map.class.isAssignableFrom(type)) return false;
        if (Class.class.isAssignableFrom(type)) return false;
        if (DS_Settings.class.isAssignableFrom(type)) return false;  // Handled separately
        return true;
    }

    /**
     * Check if a type implements DS_Settings.
     */
    public static boolean isNestedSettings(Class<?> type) {
        return DS_Settings.class.isAssignableFrom(type) && type != DS_Settings.class;
    }

    /**
     * Get all @DS_ORM annotated fields that are nested DS_Settings.
     * These are handled by recursive load/save, not as columns/properties.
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

    /**
     * Get all @DS_ORM annotated fields that are nested POJOs (non-DS_Settings).
     * These need to be handled specially by backends (flattening or nesting).
     */
    public static List<Field> getNestedPojoFields(Class<?> clazz) {
        List<Field> result = new ArrayList<>();
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.isAnnotationPresent(DS_ORM.class) && !Modifier.isStatic(field.getModifiers())) {
                    if (isNestedPojo(field.getType())) {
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
     * Check if pojo implements DS_SingleRowSettings.
     */
    public static boolean isSingleRow(DS_Settings pojo) {
        return pojo instanceof DS_SingleRowSettings;
    }

    /**
     * Check if pojo implements DS_SingleRecordFromMultiRow.
     */
    public static boolean isSingleRecordFromMultiRow(DS_Settings pojo) {
        return pojo instanceof DS_SingleRecordFromMultiRow;
    }

    /**
     * Check if pojo implements DS_MultiRowCollection.
     */
    public static boolean isMultiRowCollection(DS_Settings pojo) {
        return pojo instanceof DS_MultiRowCollection;
    }

    // =========================================================================
    // Key and Collection Handling
    // =========================================================================

    /**
     * Get the key field names for DS_SingleRecordFromMultiRow or DS_MultiRowCollection.
     * Returns null if pojo doesn't implement either interface.
     */
    public static String[] getKeyFields(DS_Settings pojo) {
        if (pojo instanceof DS_SingleRecordFromMultiRow srfmr) {
            return srfmr.getKeyFields();
        }
        if (pojo instanceof DS_MultiRowCollection mrc) {
            return mrc.getKeyFields();
        }
        return null;
    }

    /**
     * Get the collection field name for DS_MultiRowCollection.
     * Returns null if pojo doesn't implement DS_MultiRowCollection.
     */
    public static String getCollectionField(DS_Settings pojo) {
        if (pojo instanceof DS_MultiRowCollection mrc) {
            return mrc.getCollectionField();
        }
        return null;
    }

    /**
     * Get the row class for DS_MultiRowCollection.
     * Returns null if pojo doesn't implement DS_MultiRowCollection.
     */
    public static Class<?> getRowClass(DS_Settings pojo) {
        if (pojo instanceof DS_MultiRowCollection mrc) {
            return mrc.getRowClass();
        }
        return null;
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
