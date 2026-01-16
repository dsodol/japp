package com.sodol.japp.core.cfg;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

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

    // =========================================================================
    // Field Categories
    // =========================================================================

    /**
     * Category of an @DS_ORM field, determining how it should be processed.
     */
    public enum FieldCategory {
        /** Simple value: primitive, String, enum, Class<?> */
        SIMPLE,
        /** Nested DS_Cfg object, embedded in same JSON */
        NESTED,
        /** DS_Cfg stored in separate file */
        SEPARATE,
        /** Polymorphic field with _type discriminator */
        POLYMORPHIC
    }

    /**
     * Unified field info for single-pass processing.
     * Contains all metadata needed to load/save the field.
     */
    public static class ORMFieldInfo {
        public final Field field;
        public final String fieldName;
        public final Class<?> type;
        public final FieldCategory category;
        public final boolean isEnum;
        public final boolean isClass;
        public final String[] polyArgs;  // Only for POLYMORPHIC fields

        public ORMFieldInfo(Field field, FieldCategory category) {
            this(field, category, null);
        }

        public ORMFieldInfo(Field field, FieldCategory category, String[] polyArgs) {
            this.field = field;
            this.fieldName = field.getName();
            this.type = field.getType();
            this.category = category;
            this.isEnum = type.isEnum();
            this.isClass = Class.class.isAssignableFrom(type);
            this.polyArgs = polyArgs;
        }
    }

    /**
     * Get all @DS_ORM fields from a class hierarchy in a single pass.
     * Each field is categorized for appropriate processing.
     */
    public static List<ORMFieldInfo> getAllORMFields(Class<?> clazz) {
        List<ORMFieldInfo> fields = new ArrayList<>();

        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (!field.isAnnotationPresent(DS_ORM.class) || Modifier.isStatic(field.getModifiers())) {
                    continue;
                }

                FieldCategory category = categorizeField(field);
                String[] polyArgs = null;

                if (category == FieldCategory.POLYMORPHIC) {
                    DS_ORM_POLY poly = field.getAnnotation(DS_ORM_POLY.class);
                    polyArgs = poly.args();
                }

                fields.add(new ORMFieldInfo(field, category, polyArgs));
                log.trace("Field {} -> {}", field.getName(), category);
            }
        }

        return fields;
    }

    /**
     * Categorize a field based on its annotations and type.
     * Priority: POLYMORPHIC > SEPARATE > NESTED > SIMPLE
     */
    public static FieldCategory categorizeField(Field field) {
        if (field.isAnnotationPresent(DS_ORM_POLY.class)) {
            return FieldCategory.POLYMORPHIC;
        }
        if (field.isAnnotationPresent(DS_ORM_SEPARATE.class)) {
            return FieldCategory.SEPARATE;
        }
        if (DS_Cfg.class.isAssignableFrom(field.getType())) {
            return FieldCategory.NESTED;
        }
        return FieldCategory.SIMPLE;
    }

    /**
     * Check if a type is a supported simple type.
     */
    public static boolean isSimpleType(Class<?> type) {
        return type.isPrimitive() ||
               type == String.class ||
               type == Integer.class || type == Long.class ||
               type == Boolean.class || type == Double.class ||
               type.isEnum() ||
               Class.class.isAssignableFrom(type);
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
    // Annotation-based Key and Collection Discovery
    // =========================================================================

    /**
     * Find the @DS_Key field name in a class.
     * Searches the class hierarchy for exactly one field with @DS_Key.
     *
     * @param clazz The class to search
     * @return The key field name
     * @throws IllegalStateException if no @DS_Key field or multiple @DS_Key fields found
     */
    public static String getKeyField(Class<?> clazz) {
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
    public static String getCollectionField(Class<?> clazz) {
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
    public static Class<?> getRowClass(Class<?> clazz) {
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
