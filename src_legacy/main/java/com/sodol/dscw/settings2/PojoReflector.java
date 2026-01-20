package com.sodol.dscw.settings2;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reflects on POJOs to discover @DS_ORM annotated fields and map them to SQLite types.
 * Handles reading values from ResultSet and writing values to PreparedStatement.
 */
public class PojoReflector {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Represents a single @DS_ORM annotated field and its SQLite mapping.
     * For nested (flattened) fields, fieldPath contains the chain of fields to traverse.
     */
    public static class FieldInfo {
        public final Field field;          // The leaf field (for type info)
        public final String columnName;    // Column name, possibly prefixed (e.g., "bounds_x")
        public final String sqliteType;
        public final boolean nullable;
        public final boolean isEnum;
        public final boolean isClass;      // True if field is Class<?> type
        public final Field[] fieldPath;    // Path from root: [bounds, x] for nested, [x] for simple

        public FieldInfo(Field field, String columnName, String sqliteType, boolean nullable, boolean isEnum, boolean isClass) {
            this(field, columnName, sqliteType, nullable, isEnum, isClass, new Field[] { field });
        }

        public FieldInfo(Field field, String columnName, String sqliteType, boolean nullable, boolean isEnum, boolean isClass, Field[] fieldPath) {
            this.field = field;
            this.columnName = columnName;
            this.sqliteType = sqliteType;
            this.nullable = nullable;
            this.isEnum = isEnum;
            this.isClass = isClass;
            this.fieldPath = fieldPath;
        }
    }

    /**
     * Get all @DS_ORM annotated fields from a POJO class.
     * Scans the class hierarchy up to Object.
     * Flattens nested POJOs based on shouldFlatten().
     *
     * @param clazz The POJO class
     * @param pojo The POJO instance (needed to call shouldFlatten)
     */
    public static List<FieldInfo> getFields(Class<?> clazz, DS_Settings pojo) {
        return getFieldsWithPrefix(clazz, pojo, "", new Field[0]);
    }

    /**
     * Get all @DS_ORM annotated fields from a POJO class (no flattening support).
     * @deprecated Use getFields(Class, DS_Settings) for flattening support
     */
    @Deprecated
    public static List<FieldInfo> getFields(Class<?> clazz) {
        return getFieldsWithPrefix(clazz, null, "", new Field[0]);
    }

    /**
     * Internal: get fields with prefix for flattening.
     */
    private static List<FieldInfo> getFieldsWithPrefix(Class<?> clazz, DS_Settings rootPojo, String prefix, Field[] parentPath) {
        List<FieldInfo> fields = new ArrayList<>();

        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (field.isAnnotationPresent(DS_ORM.class) && !Modifier.isStatic(field.getModifiers())) {
                    FieldInfo info = mapFieldWithPrefix(field, rootPojo, prefix, parentPath);
                    if (info != null) {
                        fields.add(info);
                    } else {
                        // mapFieldWithPrefix returns null for nested POJOs that should be flattened
                        // In that case, recurse into the nested class
                        Class<?> fieldType = field.getType();
                        if (isNestedPojo(fieldType)) {
                            boolean shouldFlatten = rootPojo != null && rootPojo.shouldFlatten(field.getName());
                            if (shouldFlatten) {
                                String nestedPrefix = prefix.isEmpty() ? field.getName() : prefix + "_" + field.getName();
                                Field[] nestedPath = appendToPath(parentPath, field);
                                fields.addAll(getFieldsWithPrefix(fieldType, rootPojo, nestedPrefix, nestedPath));
                            } else {
                                throw new IllegalArgumentException(
                                    "Nested POJO field '" + field.getName() + "' requires flattening. " +
                                    "Override shouldFlatten() to return true, or separate tables are not yet supported."
                                );
                            }
                        }
                    }
                }
            }
        }

        return fields;
    }

    /**
     * Check if a type is a nested POJO (not a primitive, wrapper, String, enum, or DS_Settings).
     * DS_Settings fields are handled separately via getNestedSettingsFields().
     */
    private static boolean isNestedPojo(Class<?> type) {
        if (type.isPrimitive()) return false;
        if (type == String.class) return false;
        if (type == Integer.class || type == Long.class || type == Boolean.class || type == Double.class) return false;
        if (type.isEnum()) return false;
        if (type.isArray()) return false;
        if (java.util.Collection.class.isAssignableFrom(type)) return false;
        if (java.util.Map.class.isAssignableFrom(type)) return false;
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
     * These are handled by AppSettings2 via recursive load/save, not as columns.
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
     * Append a field to a path array.
     */
    private static Field[] appendToPath(Field[] path, Field field) {
        Field[] newPath = new Field[path.length + 1];
        System.arraycopy(path, 0, newPath, 0, path.length);
        newPath[path.length] = field;
        return newPath;
    }

    /**
     * Map a Java field to SQLite type info.
     * Returns null for nested POJOs (caller handles flattening).
     */
    private static FieldInfo mapFieldWithPrefix(Field field, DS_Settings rootPojo, String prefix, Field[] parentPath) {
        Class<?> type = field.getType();
        String baseName = field.getName();
        String columnName = prefix.isEmpty() ? baseName : prefix + "_" + baseName;
        Field[] fieldPath = appendToPath(parentPath, field);

        String sqliteType;
        boolean nullable;
        boolean isEnum = false;
        boolean isClass = false;

        // Primitives - not nullable
        if (type == int.class) {
            sqliteType = "INTEGER NOT NULL";
            nullable = false;
        } else if (type == long.class) {
            sqliteType = "INTEGER NOT NULL";
            nullable = false;
        } else if (type == boolean.class) {
            sqliteType = "INTEGER NOT NULL";
            nullable = false;
        } else if (type == double.class) {
            sqliteType = "REAL NOT NULL";
            nullable = false;
        }
        // Wrapper types - nullable
        else if (type == Integer.class) {
            sqliteType = "INTEGER";
            nullable = true;
        } else if (type == Long.class) {
            sqliteType = "INTEGER";
            nullable = true;
        } else if (type == Boolean.class) {
            sqliteType = "INTEGER";
            nullable = true;
        } else if (type == Double.class) {
            sqliteType = "REAL";
            nullable = true;
        }
        // String
        else if (type == String.class) {
            sqliteType = "TEXT";
            nullable = true;
        }
        // Enum
        else if (type.isEnum()) {
            sqliteType = "TEXT";
            nullable = true;
            isEnum = true;
        }
        // Class<?> - stored as FQCN string
        else if (Class.class.isAssignableFrom(type)) {
            sqliteType = "TEXT";
            nullable = true;
            isClass = true;
        }
        // Nested POJO - return null, caller handles flattening
        else if (isNestedPojo(type)) {
            return null;
        }
        // Nested DS_Settings - return null, handled via getNestedSettingsFields()
        else if (DS_Settings.class.isAssignableFrom(type)) {
            return null;
        }
        // Unsupported (arrays, collections, etc.)
        else {
            throw new IllegalArgumentException(
                "Unsupported field type: " + type.getName() + " for field: " + field.getName()
            );
        }

        return new FieldInfo(field, columnName, sqliteType, nullable, isEnum, isClass, fieldPath);
    }

    /**
     * Get value from POJO field.
     * Traverses fieldPath for nested fields.
     * Converts enums to their name() string.
     */
    public static Object getValue(Object pojo, FieldInfo fieldInfo) {
        try {
            // Navigate through the path to get to the leaf value
            Object current = pojo;
            for (int i = 0; i < fieldInfo.fieldPath.length - 1; i++) {
                Field f = fieldInfo.fieldPath[i];
                f.setAccessible(true);
                current = f.get(current);
                if (current == null) {
                    return null;  // Nested object is null
                }
            }

            // Get the final field value
            Field lastField = fieldInfo.fieldPath[fieldInfo.fieldPath.length - 1];
            lastField.setAccessible(true);
            Object value = lastField.get(current);

            if (value == null) {
                return null;
            }

            // Convert enum to string
            if (fieldInfo.isEnum) {
                return ((Enum<?>) value).name();
            }

            // Convert Class to FQCN string
            if (fieldInfo.isClass) {
                return ((Class<?>) value).getName();
            }

            // Convert boolean to integer
            if (value instanceof Boolean) {
                return ((Boolean) value) ? 1 : 0;
            }

            return value;
        } catch (IllegalAccessException e) {
            throw new RuntimeException("Failed to get field value: " + fieldInfo.columnName, e);
        }
    }

    /**
     * Set value on POJO field from database value.
     * Traverses fieldPath for nested fields, instantiating null objects along the way.
     * Handles type conversions (Integer to int, String to enum, etc.).
     */
    public static void setValue(Object pojo, FieldInfo fieldInfo, Object dbValue) {
        try {
            if (dbValue == null) {
                // Leave the POJO's default value in place.
                // For primitives: required (can't set null).
                // For objects: preserves meaningful defaults when column is new or was never set.
                return;
            }

            // Navigate through the path, instantiating null nested objects
            Object current = pojo;
            for (int i = 0; i < fieldInfo.fieldPath.length - 1; i++) {
                Field f = fieldInfo.fieldPath[i];
                f.setAccessible(true);
                Object next = f.get(current);
                if (next == null) {
                    // Instantiate the nested object
                    next = f.getType().getDeclaredConstructor().newInstance();
                    f.set(current, next);
                }
                current = next;
            }

            // Set the final field value
            Field lastField = fieldInfo.fieldPath[fieldInfo.fieldPath.length - 1];
            lastField.setAccessible(true);
            Class<?> fieldType = lastField.getType();

            Object converted = convertFromDb(dbValue, fieldType, fieldInfo.isEnum, fieldInfo.isClass);
            lastField.set(current, converted);

        } catch (IllegalAccessException e) {
            throw new RuntimeException("Failed to set field value: " + fieldInfo.columnName, e);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to instantiate nested object for: " + fieldInfo.columnName, e);
        }
    }

    /**
     * Convert database value to Java type.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object convertFromDb(Object dbValue, Class<?> targetType, boolean isEnum, boolean isClass) {
        if (dbValue == null) {
            return null;
        }

        // Enum from string
        if (isEnum) {
            String name = (String) dbValue;
            return Enum.valueOf((Class<Enum>) targetType, name);
        }

        // Class from FQCN string
        if (isClass) {
            String className = (String) dbValue;
            try {
                return Class.forName(className);
            } catch (ClassNotFoundException e) {
                throw new Settings2Exception("Cannot load class: " + className, e);
            }
        }

        // Boolean from integer
        if (targetType == boolean.class || targetType == Boolean.class) {
            if (dbValue instanceof Number) {
                return ((Number) dbValue).intValue() != 0;
            }
        }

        // Integer types
        if (targetType == int.class || targetType == Integer.class) {
            if (dbValue instanceof Number) {
                return ((Number) dbValue).intValue();
            }
        }

        // Long types
        if (targetType == long.class || targetType == Long.class) {
            if (dbValue instanceof Number) {
                return ((Number) dbValue).longValue();
            }
        }

        // Double types
        if (targetType == double.class || targetType == Double.class) {
            if (dbValue instanceof Number) {
                return ((Number) dbValue).doubleValue();
            }
        }

        // String
        if (targetType == String.class) {
            return dbValue.toString();
        }

        return dbValue;
    }

    /**
     * Generate table name from class.
     * FQCN with dots replaced by underscores.
     */
    public static String getTableName(Class<?> clazz) {
        return clazz.getName().replace('.', '_').replace('$', '_');
    }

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
     * Validate that a multi-row settings POJO has all its key fields.
     * Called at runtime for clearer error messages.
     */
    public static void validateKeyFields(DS_Settings pojo) {
        String[] keyFields = getKeyFields(pojo);
        if (keyFields == null || keyFields.length == 0) {
            return;
        }

        List<FieldInfo> fields = getFields(pojo.getClass());
        for (String keyField : keyFields) {
            boolean keyExists = fields.stream().anyMatch(f -> f.columnName.equals(keyField));
            if (!keyExists) {
                throw new IllegalArgumentException(
                    "Key field '" + keyField + "' not found in " + pojo.getClass().getName()
                );
            }
        }
    }

    /**
     * Expand key fields, handling flattened objects.
     * If a key field name matches a flattened object prefix, expands to all its columns.
     * Example: "frameId" -> ["frameId_subappClass", "frameId_frameClass", "frameId_suffix"]
     *
     * @param pojo The settings POJO
     * @return List of expanded column names, or null if no key fields
     */
    public static List<String> expandKeyFields(DS_Settings pojo) {
        String[] rawKeys = getKeyFields(pojo);
        if (rawKeys == null || rawKeys.length == 0) {
            return null;
        }

        List<FieldInfo> allFields = getFields(pojo.getClass(), pojo);
        List<String> expanded = new ArrayList<>();

        for (String key : rawKeys) {
            // Check if key is a flattened object prefix
            String prefix = key + "_";
            List<String> matching = allFields.stream()
                .filter(f -> f.columnName.startsWith(prefix))
                .map(f -> f.columnName)
                .toList();

            if (!matching.isEmpty()) {
                // Key is a flattened object - add all its columns
                expanded.addAll(matching);
            } else {
                // Key is a regular column
                expanded.add(key);
            }
        }

        return expanded;
    }

    // ========== Composite Key Support ==========

    /**
     * Check if a field type is a composite key.
     * Composite keys extend DS_SettingsCompositeKey and have a Map constructor
     * that the ORM uses to reconstruct them from flattened columns.
     *
     * @param fieldType The field's type
     * @return true if the type extends DS_SettingsCompositeKey
     */
    public static boolean isCompositeKey(Class<?> fieldType) {
        return DS_SettingsCompositeKey.class.isAssignableFrom(fieldType);
    }

    /**
     * Get the Map constructor for a composite key class.
     * The constructor must accept a single Map&lt;String, Object&gt; parameter.
     *
     * @param keyClass The composite key class
     * @return The Map constructor
     * @throws IllegalArgumentException if the constructor is not found
     */
    @SuppressWarnings("unchecked")
    public static Constructor<? extends DS_SettingsCompositeKey> getCompositeKeyConstructor(Class<?> keyClass) {
        try {
            return (Constructor<? extends DS_SettingsCompositeKey>) keyClass.getConstructor(Map.class);
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException(
                keyClass.getName() + " must have a public constructor(Map<String, Object>)", e);
        }
    }

    /**
     * Construct a composite key from column values.
     * Collects all columns with the given prefix, strips the prefix,
     * and passes the values to the key's Map constructor.
     *
     * @param keyClass The composite key class
     * @param columnValues All column values from the database row
     * @param fieldName The field name (used as prefix, e.g., "frameId")
     * @return The constructed composite key object
     */
    public static Object constructCompositeKey(Class<?> keyClass, Map<String, Object> columnValues, String fieldName) {
        try {
            Constructor<? extends DS_SettingsCompositeKey> ctor = getCompositeKeyConstructor(keyClass);

            // Collect values with prefix stripped
            String prefix = fieldName + "_";
            Map<String, Object> keyValues = new java.util.HashMap<>();
            for (Map.Entry<String, Object> entry : columnValues.entrySet()) {
                if (entry.getKey().startsWith(prefix)) {
                    String keyFieldName = entry.getKey().substring(prefix.length());
                    keyValues.put(keyFieldName, entry.getValue());
                }
            }

            return ctor.newInstance(keyValues);
        } catch (ReflectiveOperationException e) {
            throw new Settings2Exception("Failed to construct composite key: " + keyClass.getName(), e);
        }
    }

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
}
