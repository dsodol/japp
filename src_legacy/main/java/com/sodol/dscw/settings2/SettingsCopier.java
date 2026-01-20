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
 * Deep-copies settings objects using the same "protected fields = persisted" convention as the ORM.
 * 
 * Used by options dialogs to create work copies:
 * 1. Dialog creates work copy via new DefaultSubappSettings()
 * 2. SettingsCopier.copy(workCopy, original) populates it
 * 3. User edits workCopy
 * 4. On OK: SettingsCopier.copy(original, workCopy) commits changes
 * 5. On Cancel: workCopy is discarded, original unchanged
 */
public class SettingsCopier {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Deep-copy all protected field values from source into target.
     * Both must be the same type.
     * 
     * @param target The object to copy INTO (must already exist)
     * @param source The object to copy FROM
     * @param <T> The settings type
     */
    public static <T> void copy(T target, T source) {
        if (target == null || source == null) {
            return;
        }
        if (target.getClass() != source.getClass()) {
            throw new IllegalArgumentException(
                "Target and source must be same type. Target: " + target.getClass().getName() +
                ", Source: " + source.getClass().getName());
        }
        try {
            copyFields(target, source, target.getClass());
        } catch (ReflectiveOperationException e) {
            throw new Settings2Exception("Failed to copy settings: " + target.getClass().getName(), e);
        }
    }

    /**
     * Copy all protected fields from source to target, walking the class hierarchy.
     */
    private static void copyFields(Object target, Object source, Class<?> clazz) throws ReflectiveOperationException {
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (!isProtected(field) || isStatic(field)) {
                    continue;
                }
                field.setAccessible(true);
                copyField(field, target, source);
            }
        }
    }

    /**
     * Copy a single field from source to target, handling different types appropriately.
     */
    private static void copyField(Field field, Object target, Object source) throws ReflectiveOperationException {
        Object value = field.get(source);
        Class<?> type = field.getType();

        if (isSimpleType(type)) {
            // Direct assignment - primitives, wrappers, String, enums, Class<?>, composite keys
            field.set(target, value);
        }
        else if (DS_MultiRowCollection.class.isAssignableFrom(type)) {
            // Copy collection rows
            DS_MultiRowCollection targetColl = (DS_MultiRowCollection) field.get(target);
            DS_MultiRowCollection sourceColl = (DS_MultiRowCollection) value;
            if (targetColl != null && sourceColl != null) {
                copyCollectionRows(targetColl, sourceColl);
            }
        }
        else if (DS_Settings.class.isAssignableFrom(type)) {
            // Recursive copy into existing target object
            Object targetNested = field.get(target);
            if (targetNested != null && value != null) {
                copy(targetNested, value);
            }
        }
        else if (isNestedPojo(type)) {
            // Flattened POJO - create new instance, copy fields into it
            if (value != null) {
                Object newInstance = type.getDeclaredConstructor().newInstance();
                copyFields(newInstance, value, type);
                field.set(target, newInstance);
            } else {
                field.set(target, null);
            }
        }
        // Unsupported types (arrays, collections not implementing DS_MultiRowCollection, maps) are skipped
    }

    /**
     * Copy rows from source collection to target collection.
     * Creates new row instances and deep-copies each row.
     */
    @SuppressWarnings("unchecked")
    private static void copyCollectionRows(DS_MultiRowCollection target, DS_MultiRowCollection source) 
            throws ReflectiveOperationException {
        String collFieldName = source.getCollectionField();
        Class<?> rowClass = source.getRowClass();

        Field collField = findField(source.getClass(), collFieldName);
        if (collField == null) {
            throw new Settings2Exception("Collection field not found: " + collFieldName + 
                " in " + source.getClass().getName());
        }
        collField.setAccessible(true);

        List<?> sourceRows = (List<?>) collField.get(source);
        List<Object> targetRows = new ArrayList<>();

        if (sourceRows != null) {
            for (Object sourceRow : sourceRows) {
                Object newRow = rowClass.getDeclaredConstructor().newInstance();
                copyFields(newRow, sourceRow, rowClass);
                targetRows.add(newRow);
            }
        }

        collField.set(target, targetRows);
    }

    /**
     * Find a field by name in a class hierarchy (checks declared fields in class and superclasses).
     */
    private static Field findField(Class<?> clazz, String fieldName) {
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(fieldName);
            } catch (NoSuchFieldException ignored) {
                // Continue searching in superclass
            }
        }
        return null;
    }

    /**
     * Check if a type is "simple" and can be directly assigned.
     * Simple types: primitives, wrappers, String, enums, Class<?>, composite keys.
     */
    private static boolean isSimpleType(Class<?> type) {
        return type.isPrimitive()
            || type == String.class
            || type == Integer.class
            || type == Long.class
            || type == Boolean.class
            || type == Double.class
            || type == Float.class
            || type == Short.class
            || type == Byte.class
            || type == Character.class
            || type.isEnum()
            || Class.class.isAssignableFrom(type)
            || DS_SettingsCompositeKey.class.isAssignableFrom(type);
    }

    /**
     * Check if a type is a nested POJO that should be deep-copied.
     * Not simple, not DS_Settings, not array/collection/map.
     */
    private static boolean isNestedPojo(Class<?> type) {
        return !isSimpleType(type)
            && !DS_Settings.class.isAssignableFrom(type)
            && !type.isArray()
            && !Collection.class.isAssignableFrom(type)
            && !Map.class.isAssignableFrom(type);
    }

    private static boolean isProtected(Field field) {
        return Modifier.isProtected(field.getModifiers());
    }

    private static boolean isStatic(Field field) {
        return Modifier.isStatic(field.getModifiers());
    }
}
