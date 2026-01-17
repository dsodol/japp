package com.sodol.japp.core.cfg;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * JSON-based persistence backend for configuration POJOs.
 *
 * <p>POJOs implement {@link DS_SingleRowCfg} or {@link DS_SingleRecordFromMultiRow}
 * - no Jackson annotations required.
 *
 * <h2>How It Works</h2>
 * <p>Jackson is used <b>only as a JSON parser</b> - {@code readTree()} and {@code writeValue()}.
 * All POJO-JSON mapping is done manually via reflection.
 *
 * <h2>File Layout</h2>
 * <p>One JSON file per POJO class:
 * <pre>{@code
 * {baseDir}/{FQCN_with_underscores}.json
 * Example: data_runtime/com_sodol_japp_MyCfg.json
 * }</pre>
 *
 * <h2>JSON Structure by Interface</h2>
 * <table border="1">
 *   <tr><th>Interface</th><th>JSON Structure</th></tr>
 *   <tr><td>{@link DS_SingleRowCfg}</td><td>{@code { "field1": val, "nested": { "x": 1 } }}</td></tr>
 *   <tr><td>{@link DS_SingleRecordFromMultiRow}</td><td>{@code { "key1": { ... }, "key2": { ... } }}</td></tr>
 * </table>
 *
 * <h2>Standalone Collections</h2>
 * <p>Use {@code loadMap()}, {@code saveMap()}, {@code loadList()}, etc. for collections
 * stored in their own files. File name derived from row class.
 *
 * <h2>Schema Evolution</h2>
 * <ul>
 *   <li><b>Missing JSON fields:</b> POJO defaults preserved</li>
 *   <li><b>Extra JSON fields:</b> Ignored (we never request them)</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>All public methods are {@code synchronized}. Safe to call from any thread.
 *
 * <h2>Usage</h2>
 * <pre>{@code
 * // 1. Initialize once at startup
 * AppCfgJson.init(Path.of("data_runtime"));
 *
 * // 2. Load/save throughout app lifetime
 * MyCfg cfg = AppCfgJson.load(new MyCfg());
 * cfg.setValue("foo");
 * AppCfgJson.save(cfg);
 *
 * // 3. Standalone collections
 * Map<String, MyRow> map = AppCfgJson.loadMap(MyRow.class);
 * AppCfgJson.saveMap(map, MyRow.class);
 * }</pre>
 *
 * @see PojoReflectorCore Shared reflection utilities
 */
public class AppCfgJson {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final ObjectMapper mapper = new ObjectMapper();
    private static Path baseDir;
    private static final Map<Class<?>, Path> classDirectories = new HashMap<>();

    // =========================================================================
    // Lifecycle
    // =========================================================================

    /**
     * Initialize the JSON settings backend.
     *
     * @param directory Base directory for JSON files (e.g., data_runtime/)
     */
    public static synchronized void init(Path directory) {
        init(directory, null);
    }

    /**
     * Initialize the JSON settings backend with an organizing class.
     * If organizingClass is provided, the actual directory becomes directory/{organizingClassName}/.
     *
     * @param directory Base directory for JSON files
     * @param organizingClass Optional class to create subdirectory from (null = use directory directly)
     */
    public static synchronized void init(Path directory, Class<?> organizingClass) {
        if (baseDir != null) {
            throw new IllegalStateException("AppCfgJson already initialized. Call close() first.");
        }

        baseDir = resolveDirectory(directory, organizingClass);
        log.info("AppCfgJson initialized with directory: {}", baseDir);

        ensureDirectoryExists(baseDir);
    }

    /**
     * Close the JSON settings backend.
     */
    public static synchronized void close() {
        baseDir = null;
        classDirectories.clear();
        log.info("AppCfgJson closed.");
    }

    /**
     * Check if initialized.
     */
    public static synchronized boolean isInitialized() {
        return baseDir != null;
    }

    /**
     * Register a custom directory for a specific config class.
     *
     * @param cfgClass The config class
     * @param directory The directory to store its JSON file
     */
    public static synchronized void setDirectoryForClass(Class<?> cfgClass, Path directory) {
        setDirectoryForClass(cfgClass, directory, null);
    }

    /**
     * Register a custom directory for a specific config class with an organizing class.
     * If organizingClass is provided, the actual directory becomes directory/{organizingClassName}/.
     *
     * @param cfgClass The config class
     * @param directory Base directory
     * @param organizingClass Optional class to create subdirectory from (null = use directory directly)
     */
    public static synchronized void setDirectoryForClass(Class<?> cfgClass, Path directory, Class<?> organizingClass) {
        Path resolved = resolveDirectory(directory, organizingClass);
        classDirectories.put(cfgClass, resolved);
        log.debug("Registered directory for {}: {}", cfgClass.getSimpleName(), resolved);
    }

    // =========================================================================
    // Load
    // =========================================================================

    /**
     * Load settings from JSON file into POJO.
     * Creates file if it doesn't exist (with POJO defaults).
     *
     * @param pojo Settings POJO instance with defaults set in constructor
     * @return The same instance, populated with JSON values
     */
    public static synchronized <T extends DS_Cfg> T load(T pojo) {
        if (baseDir == null) {
            throw new CfgException("AppCfgJson not initialized. Call init() first.");
        }

        try {
            Path file = getFilePath(pojo.getClass());

            if (!Files.exists(file)) {
                log.trace("File does not exist, using defaults: {}", file);
                return pojo;
            }

            JsonNode root = mapper.readTree(file.toFile());

            if (PojoReflectorCore.isSingleRow(pojo)) {
                loadObjectFromNode(pojo, root, null);  // null = root level
            } else if (PojoReflectorCore.isSingleRecordFromMultiRow(pojo)) {
                String key = buildKey(pojo);
                JsonNode record = root.get(key);
                if (record != null && !record.isNull()) {
                    loadObjectFromNode(pojo, record, null);
                } else {
                    log.trace("No record found for key '{}', using defaults", key);
                }
            }

            log.trace("Loaded {} from {}", pojo.getClass().getSimpleName(), file.getFileName());
            return pojo;

        } catch (IOException e) {
            throw new CfgException("Failed to load " + pojo.getClass().getSimpleName(), e);
        }
    }

    // =========================================================================
    // Standalone Collection Load/Save
    // =========================================================================

    /**
     * Load a Map from its own JSON file.
     * File name derived from row class: {rowClass}__collection.json
     * Key extracted from @DS_Key field in row class.
     *
     * @param rowClass The row class (must have @DS_Key)
     * @return Map keyed by @DS_Key field value
     */
    @SuppressWarnings("unchecked")
    public static synchronized <K, V extends DS_Cfg> Map<K, V> loadMap(Class<V> rowClass) {
        if (baseDir == null) {
            throw new CfgException("AppCfgJson not initialized. Call init() first.");
        }
        if (!PojoReflectorCore.hasKeyField(rowClass)) {
            throw new CfgException("Map requires @DS_Key in row class: " + rowClass.getName());
        }

        Map<K, V> result = new LinkedHashMap<>();
        Path file = getCollectionFilePath(rowClass);

        if (!Files.exists(file)) {
            log.trace("Collection file does not exist, returning empty map: {}", file);
            return result;
        }

        try {
            JsonNode root = mapper.readTree(file.toFile());
            if (!root.isArray()) {
                log.warn("Expected JSON array for collection, got: {}", root.getNodeType());
                return result;
            }

            String keyFieldName = PojoReflectorCore.getKeyField(rowClass);

            for (JsonNode rowNode : root) {
                V row = rowClass.getDeclaredConstructor().newInstance();
                row.loadFromNode(rowNode, null);

                Field keyField = PojoReflectorCore.getField(rowClass, keyFieldName);
                if (keyField != null) {
                    keyField.setAccessible(true);
                    K keyValue = (K) keyField.get(row);
                    result.put(keyValue, row);
                }
            }

            log.trace("Loaded {} rows from {}", result.size(), file.getFileName());
            return result;

        } catch (IOException e) {
            throw new CfgException("Failed to load collection " + rowClass.getSimpleName(), e);
        } catch (Exception e) {
            throw new CfgException("Failed to instantiate row class " + rowClass.getSimpleName(), e);
        }
    }

    /**
     * Save a Map to its own JSON file.
     * File name derived from row class: {rowClass}__collection.json
     *
     * @param map The map to save
     * @param rowClass The row class (must have @DS_Key)
     */
    public static synchronized <K, V extends DS_Cfg> void saveMap(Map<K, V> map, Class<V> rowClass) {
        if (baseDir == null) {
            throw new CfgException("AppCfgJson not initialized. Call init() first.");
        }
        if (!PojoReflectorCore.hasKeyField(rowClass)) {
            throw new CfgException("Map requires @DS_Key in row class: " + rowClass.getName());
        }

        try {
            Path file = getCollectionFilePath(rowClass);
            ensureDirectoryExists(file.getParent());

            ArrayNode root = mapper.createArrayNode();
            for (V row : map.values()) {
                root.add(row.saveToNode());
            }

            writeJsonArray(file, root);
            log.trace("Saved {} rows to {}", map.size(), file.getFileName());

        } catch (IOException e) {
            throw new CfgException("Failed to save collection " + rowClass.getSimpleName(), e);
        }
    }

    /**
     * Load a List from its own JSON file.
     * File name derived from row class: {rowClass}__collection.json
     *
     * @param rowClass The row class
     * @return List of rows
     */
    public static synchronized <V extends DS_Cfg> List<V> loadList(Class<V> rowClass) {
        if (baseDir == null) {
            throw new CfgException("AppCfgJson not initialized. Call init() first.");
        }

        List<V> result = new ArrayList<>();
        Path file = getCollectionFilePath(rowClass);

        if (!Files.exists(file)) {
            log.trace("Collection file does not exist, returning empty list: {}", file);
            return result;
        }

        try {
            JsonNode root = mapper.readTree(file.toFile());
            if (!root.isArray()) {
                log.warn("Expected JSON array for collection, got: {}", root.getNodeType());
                return result;
            }

            for (JsonNode rowNode : root) {
                V row = rowClass.getDeclaredConstructor().newInstance();
                row.loadFromNode(rowNode, null);
                result.add(row);
            }

            log.trace("Loaded {} rows from {}", result.size(), file.getFileName());
            return result;

        } catch (IOException e) {
            throw new CfgException("Failed to load collection " + rowClass.getSimpleName(), e);
        } catch (Exception e) {
            throw new CfgException("Failed to instantiate row class " + rowClass.getSimpleName(), e);
        }
    }

    /**
     * Save a List to its own JSON file.
     * File name derived from row class: {rowClass}__collection.json
     *
     * @param list The list to save
     * @param rowClass The row class
     */
    public static synchronized <V extends DS_Cfg> void saveList(List<V> list, Class<V> rowClass) {
        if (baseDir == null) {
            throw new CfgException("AppCfgJson not initialized. Call init() first.");
        }

        try {
            Path file = getCollectionFilePath(rowClass);
            ensureDirectoryExists(file.getParent());

            ArrayNode root = mapper.createArrayNode();
            for (V row : list) {
                root.add(row.saveToNode());
            }

            writeJsonArray(file, root);
            log.trace("Saved {} rows to {}", list.size(), file.getFileName());

        } catch (IOException e) {
            throw new CfgException("Failed to save collection " + rowClass.getSimpleName(), e);
        }
    }

    /**
     * Load a Set from its own JSON file.
     * File name derived from row class: {rowClass}__collection.json
     *
     * @param rowClass The row class (must have @DS_Key)
     * @return Set of rows (uniqueness by @DS_Key)
     */
    public static synchronized <V extends DS_Cfg> Set<V> loadSet(Class<V> rowClass) {
        if (baseDir == null) {
            throw new CfgException("AppCfgJson not initialized. Call init() first.");
        }
        if (!PojoReflectorCore.hasKeyField(rowClass)) {
            throw new CfgException("Set requires @DS_Key in row class: " + rowClass.getName());
        }

        Set<V> result = new LinkedHashSet<>();
        Path file = getCollectionFilePath(rowClass);

        if (!Files.exists(file)) {
            log.trace("Collection file does not exist, returning empty set: {}", file);
            return result;
        }

        try {
            JsonNode root = mapper.readTree(file.toFile());
            if (!root.isArray()) {
                log.warn("Expected JSON array for collection, got: {}", root.getNodeType());
                return result;
            }

            for (JsonNode rowNode : root) {
                V row = rowClass.getDeclaredConstructor().newInstance();
                row.loadFromNode(rowNode, null);
                result.add(row);
            }

            log.trace("Loaded {} rows from {}", result.size(), file.getFileName());
            return result;

        } catch (IOException e) {
            throw new CfgException("Failed to load collection " + rowClass.getSimpleName(), e);
        } catch (Exception e) {
            throw new CfgException("Failed to instantiate row class " + rowClass.getSimpleName(), e);
        }
    }

    /**
     * Save a Set to its own JSON file.
     * File name derived from row class: {rowClass}__collection.json
     *
     * @param set The set to save
     * @param rowClass The row class (must have @DS_Key)
     */
    public static synchronized <V extends DS_Cfg> void saveSet(Set<V> set, Class<V> rowClass) {
        if (baseDir == null) {
            throw new CfgException("AppCfgJson not initialized. Call init() first.");
        }
        if (!PojoReflectorCore.hasKeyField(rowClass)) {
            throw new CfgException("Set requires @DS_Key in row class: " + rowClass.getName());
        }

        try {
            Path file = getCollectionFilePath(rowClass);
            ensureDirectoryExists(file.getParent());

            ArrayNode root = mapper.createArrayNode();
            for (V row : set) {
                root.add(row.saveToNode());
            }

            writeJsonArray(file, root);
            log.trace("Saved {} rows to {}", set.size(), file.getFileName());

        } catch (IOException e) {
            throw new CfgException("Failed to save collection " + rowClass.getSimpleName(), e);
        }
    }

    /**
     * Get file path for a standalone collection.
     */
    private static Path getCollectionFilePath(Class<?> rowClass) {
        String fileName = PojoReflectorCore.getCollectionStorageKey(rowClass) + ".json";
        return baseDir.resolve(fileName);
    }

    // =========================================================================
    // Load POJO from Node
    // =========================================================================

    /**
     * Load field values from a JSON node into a POJO.
     * Single-pass tree traversal: each field examined once, categorized, processed.
     * Called by DS_Cfg.loadFromNode() default implementation.
     *
     * @param pojo The object to load into
     * @param node The JSON node containing field values
     * @param parentPojo The parent object (for resolving polymorphic constructor args), null for root
     */
    static void loadObjectFromNode(Object pojo, JsonNode node, Object parentPojo) {
        Class<?> clazz = pojo.getClass();
        log.trace("loadFromNode: {} ({} fields)", clazz.getSimpleName(),
            PojoReflectorCore.getAllORMFields(clazz).size());

        for (PojoReflectorCore.ORMFieldInfo fieldInfo : PojoReflectorCore.getAllORMFields(clazz)) {
            try {
                switch (fieldInfo.category) {
                    case SIMPLE -> loadSimpleField(pojo, node, fieldInfo);
                    case NESTED -> loadNestedField(pojo, node, fieldInfo);
                    case SEPARATE -> loadSeparateField(pojo, fieldInfo);
                    case POLYMORPHIC -> loadPolymorphicField(pojo, node, fieldInfo, parentPojo);
                    case COLLECTION -> loadCollectionField(pojo, node, fieldInfo);
                }
            } catch (Exception e) {
                log.warn("Failed to load field '{}': {}", fieldInfo.fieldName, e.getMessage());
            }
        }
    }

    private static void loadSimpleField(Object pojo, JsonNode node, PojoReflectorCore.ORMFieldInfo fieldInfo) throws Exception {
        JsonNode valueNode = node.get(fieldInfo.fieldName);
        if (valueNode == null || valueNode.isNull()) {
            return;  // Keep POJO default
        }

        Object value = nodeToValue(valueNode, fieldInfo.type, fieldInfo.isEnum, fieldInfo.isClass);
        fieldInfo.field.setAccessible(true);
        fieldInfo.field.set(pojo, value);
    }

    private static void loadNestedField(Object pojo, JsonNode node, PojoReflectorCore.ORMFieldInfo fieldInfo) throws Exception {
        fieldInfo.field.setAccessible(true);
        DS_Cfg nestedCfg = (DS_Cfg) fieldInfo.field.get(pojo);

        if (nestedCfg == null) {
            log.warn("Nested field '{}' is null, skipping", fieldInfo.fieldName);
            return;
        }

        JsonNode nestedNode = node.get(fieldInfo.fieldName);
        if (nestedNode != null && !nestedNode.isNull()) {
            nestedCfg.loadFromNode(nestedNode, pojo);  // Via interface
        }
    }

    private static void loadSeparateField(Object pojo, PojoReflectorCore.ORMFieldInfo fieldInfo) throws Exception {
        fieldInfo.field.setAccessible(true);
        DS_Cfg separateCfg = (DS_Cfg) fieldInfo.field.get(pojo);

        if (separateCfg == null) {
            log.warn("Separate field '{}' is null, skipping", fieldInfo.fieldName);
            return;
        }

        load(separateCfg);  // Load from its own file
    }

    private static void loadPolymorphicField(Object pojo, JsonNode node, PojoReflectorCore.ORMFieldInfo fieldInfo, Object parentPojo) throws Exception {
        JsonNode polyNode = node.get(fieldInfo.fieldName);
        if (polyNode == null || polyNode.isNull()) {
            log.trace("Polymorphic field '{}' not in JSON, skipping", fieldInfo.fieldName);
            return;
        }

        // Read _type
        JsonNode typeNode = polyNode.get("_type");
        if (typeNode == null || typeNode.isNull()) {
            log.warn("Polymorphic field '{}' missing _type, skipping", fieldInfo.fieldName);
            return;
        }

        String typeName = typeNode.asText();
        Class<?> concreteClass = Class.forName(typeName);
        log.trace("Polymorphic field '{}' -> {}", fieldInfo.fieldName, concreteClass.getSimpleName());

        // Resolve constructor args from parent pojo's fields
        Class<?> parentClass = pojo.getClass();
        Object[] argValues = new Object[fieldInfo.polyArgs.length];
        Class<?>[] argTypes = new Class<?>[fieldInfo.polyArgs.length];

        for (int i = 0; i < fieldInfo.polyArgs.length; i++) {
            String argFieldName = fieldInfo.polyArgs[i];
            Field argField = PojoReflectorCore.findField(parentClass, argFieldName);
            argField.setAccessible(true);
            argValues[i] = argField.get(pojo);
            argTypes[i] = argField.getType();
        }

        // Instantiate
        java.lang.reflect.Constructor<?> constructor = concreteClass.getConstructor(argTypes);
        Object instance = constructor.newInstance(argValues);

        // Load via interface (allows custom load logic)
        ((DS_Cfg) instance).loadFromNode(polyNode, pojo);

        // Set on parent
        fieldInfo.field.setAccessible(true);
        fieldInfo.field.set(pojo, instance);

        log.trace("Polymorphic field '{}' loaded as {}", fieldInfo.fieldName, concreteClass.getSimpleName());
    }

    @SuppressWarnings("unchecked")
    private static void loadCollectionField(Object pojo, JsonNode node, PojoReflectorCore.ORMFieldInfo fieldInfo) throws Exception {
        JsonNode collectionNode = node.get(fieldInfo.fieldName);
        if (collectionNode == null || collectionNode.isNull()) {
            return;  // Keep POJO default
        }

        Class<?> elementType = PojoReflectorCore.getCollectionElementType(fieldInfo.field);
        boolean isElementCfg = elementType != null && DS_Cfg.class.isAssignableFrom(elementType);

        fieldInfo.field.setAccessible(true);

        if (Map.class.isAssignableFrom(fieldInfo.type)) {
            loadMapField(pojo, fieldInfo, collectionNode, elementType, isElementCfg);
        } else if (List.class.isAssignableFrom(fieldInfo.type)) {
            loadListField(pojo, fieldInfo, collectionNode, elementType, isElementCfg);
        } else if (Set.class.isAssignableFrom(fieldInfo.type)) {
            loadSetField(pojo, fieldInfo, collectionNode, elementType, isElementCfg);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void loadMapField(Object pojo, PojoReflectorCore.ORMFieldInfo fieldInfo, JsonNode collectionNode,
                                     Class<?> elementType, boolean isElementCfg) throws Exception {
        Map map = new LinkedHashMap<>();

        if (isElementCfg) {
            // Map<K, V extends DS_Cfg> stored as array with @DS_Key
            if (!collectionNode.isArray()) {
                log.warn("Expected JSON array for Map<K, DS_Cfg>, got: {}", collectionNode.getNodeType());
                return;
            }

            Class<?> rowClass = elementType;
            if (!PojoReflectorCore.hasKeyField(rowClass)) {
                throw new CfgException("Map field '" + fieldInfo.fieldName + "' requires @DS_Key in element type: " + rowClass.getName());
            }
            String keyFieldName = PojoReflectorCore.getKeyField(rowClass);

            for (JsonNode rowNode : collectionNode) {
                DS_Cfg row = (DS_Cfg) rowClass.getDeclaredConstructor().newInstance();
                row.loadFromNode(rowNode, pojo);

                Field keyField = PojoReflectorCore.getField(rowClass, keyFieldName);
                if (keyField != null) {
                    keyField.setAccessible(true);
                    Object keyValue = keyField.get(row);
                    map.put(keyValue, row);
                }
            }
        } else {
            // Map<K, SimpleType> stored as JSON object
            if (!collectionNode.isObject()) {
                log.warn("Expected JSON object for Map<K, SimpleType>, got: {}", collectionNode.getNodeType());
                return;
            }

            Class<?> keyType = PojoReflectorCore.getMapKeyType(fieldInfo.field);
            for (var entry : collectionNode.properties()) {
                Object key = convertSimpleKey(entry.getKey(), keyType);
                Object value = nodeToValue(entry.getValue(), elementType, elementType.isEnum(), false);
                map.put(key, value);
            }
        }

        fieldInfo.field.set(pojo, map);
        log.trace("Loaded {} entries into map field '{}'", map.size(), fieldInfo.fieldName);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void loadListField(Object pojo, PojoReflectorCore.ORMFieldInfo fieldInfo, JsonNode collectionNode,
                                      Class<?> elementType, boolean isElementCfg) throws Exception {
        if (!collectionNode.isArray()) {
            log.warn("Expected JSON array for List, got: {}", collectionNode.getNodeType());
            return;
        }

        List list = new ArrayList<>();

        for (JsonNode elemNode : collectionNode) {
            if (isElementCfg) {
                DS_Cfg row = (DS_Cfg) elementType.getDeclaredConstructor().newInstance();
                row.loadFromNode(elemNode, pojo);
                list.add(row);
            } else {
                Object value = nodeToValue(elemNode, elementType, elementType.isEnum(), false);
                list.add(value);
            }
        }

        fieldInfo.field.set(pojo, list);
        log.trace("Loaded {} elements into list field '{}'", list.size(), fieldInfo.fieldName);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void loadSetField(Object pojo, PojoReflectorCore.ORMFieldInfo fieldInfo, JsonNode collectionNode,
                                     Class<?> elementType, boolean isElementCfg) throws Exception {
        if (!collectionNode.isArray()) {
            log.warn("Expected JSON array for Set, got: {}", collectionNode.getNodeType());
            return;
        }

        if (isElementCfg && !PojoReflectorCore.hasKeyField(elementType)) {
            throw new CfgException("Set field '" + fieldInfo.fieldName + "' requires @DS_Key in element type: " + elementType.getName());
        }

        Set set = new LinkedHashSet<>();

        for (JsonNode elemNode : collectionNode) {
            if (isElementCfg) {
                DS_Cfg row = (DS_Cfg) elementType.getDeclaredConstructor().newInstance();
                row.loadFromNode(elemNode, pojo);
                set.add(row);
            } else {
                Object value = nodeToValue(elemNode, elementType, elementType.isEnum(), false);
                set.add(value);
            }
        }

        fieldInfo.field.set(pojo, set);
        log.trace("Loaded {} elements into set field '{}'", set.size(), fieldInfo.fieldName);
    }

    private static Object convertSimpleKey(String stringKey, Class<?> keyType) {
        if (keyType == String.class) {
            return stringKey;
        }
        if (keyType == Integer.class || keyType == int.class) {
            return Integer.parseInt(stringKey);
        }
        if (keyType == Long.class || keyType == long.class) {
            return Long.parseLong(stringKey);
        }
        return stringKey;  // Fallback
    }

    /**
     * Convert a JSON node to a Java value.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object nodeToValue(JsonNode node, Class<?> type, boolean isEnum, boolean isClass) {
        if (node == null || node.isNull()) {
            return null;
        }

        if (type == String.class) {
            return node.asText();
        }
        if (type == int.class || type == Integer.class) {
            return node.asInt();
        }
        if (type == long.class || type == Long.class) {
            return node.asLong();
        }
        if (type == boolean.class || type == Boolean.class) {
            return node.asBoolean();
        }
        if (type == double.class || type == Double.class) {
            return node.asDouble();
        }
        if (isEnum) {
            return Enum.valueOf((Class<Enum>) type, node.asText());
        }
        if (isClass) {
            try {
                return Class.forName(node.asText());
            } catch (ClassNotFoundException e) {
                throw new CfgException("Cannot load class: " + node.asText(), e);
            }
        }

        return null;
    }

    // =========================================================================
    // Save
    // =========================================================================

    /**
     * Save POJO settings to JSON file.
     *
     * @param pojo Settings POJO instance with values to save
     */
    public static synchronized void save(DS_Cfg pojo) {
        if (baseDir == null) {
            throw new CfgException("AppCfgJson not initialized. Call init() first.");
        }

        try {
            Path file = getFilePath(pojo.getClass());
            ensureDirectoryExists(file.getParent());

            if (PojoReflectorCore.isSingleRow(pojo)) {
                ObjectNode root = objectToNode(pojo);
                writeJson(file, root);

            } else if (PojoReflectorCore.isSingleRecordFromMultiRow(pojo)) {
                // Read existing, merge, write
                ObjectNode root = readOrCreateObject(file);
                String key = buildKey(pojo);
                root.set(key, objectToNode(pojo));
                writeJson(file, root);
            }

            log.trace("Saved {} to {}", pojo.getClass().getSimpleName(), file.getFileName());

        } catch (IOException e) {
            throw new CfgException("Failed to save " + pojo.getClass().getSimpleName(), e);
        }

        // Cascade save separate DS_Cfg fields (outside try-catch, each saves to own file)
        for (PojoReflectorCore.ORMFieldInfo fieldInfo : PojoReflectorCore.getAllORMFields(pojo.getClass())) {
            if (fieldInfo.category != PojoReflectorCore.FieldCategory.SEPARATE) {
                continue;
            }
            try {
                fieldInfo.field.setAccessible(true);
                DS_Cfg separateCfg = (DS_Cfg) fieldInfo.field.get(pojo);

                if (separateCfg == null) {
                    log.warn("Separate DS_Cfg field '{}' is null, skipping save", fieldInfo.fieldName);
                    continue;
                }

                save(separateCfg);  // Recursive: saves to its own file
            } catch (Exception e) {
                log.warn("Failed to save separate DS_Cfg field '{}': {}", fieldInfo.fieldName, e.getMessage());
            }
        }
    }

    /**
     * Convert a POJO to a JSON ObjectNode.
     * Single-pass tree traversal: each field examined once, categorized, processed.
     * Called by DS_Cfg.saveToNode() default implementation.
     */
    static ObjectNode objectToNode(Object pojo) {
        ObjectNode node = mapper.createObjectNode();
        Class<?> clazz = pojo.getClass();

        for (PojoReflectorCore.ORMFieldInfo fieldInfo : PojoReflectorCore.getAllORMFields(clazz)) {
            try {
                switch (fieldInfo.category) {
                    case SIMPLE -> saveSimpleField(pojo, node, fieldInfo);
                    case NESTED -> saveNestedField(pojo, node, fieldInfo);
                    case SEPARATE -> { /* Separate fields saved via cascade in save() */ }
                    case POLYMORPHIC -> savePolymorphicField(pojo, node, fieldInfo);
                    case COLLECTION -> saveCollectionField(pojo, node, fieldInfo);
                }
            } catch (Exception e) {
                log.warn("Failed to save field '{}': {}", fieldInfo.fieldName, e.getMessage());
            }
        }

        return node;
    }

    private static void saveSimpleField(Object pojo, ObjectNode node, PojoReflectorCore.ORMFieldInfo fieldInfo) throws Exception {
        fieldInfo.field.setAccessible(true);
        Object value = fieldInfo.field.get(pojo);
        addValueToNode(node, fieldInfo.fieldName, value, fieldInfo.type, fieldInfo.isEnum, fieldInfo.isClass);
    }

    private static void saveNestedField(Object pojo, ObjectNode node, PojoReflectorCore.ORMFieldInfo fieldInfo) throws Exception {
        fieldInfo.field.setAccessible(true);
        DS_Cfg nestedCfg = (DS_Cfg) fieldInfo.field.get(pojo);

        if (nestedCfg == null) {
            log.warn("Nested field '{}' is null, skipping", fieldInfo.fieldName);
            return;
        }

        node.set(fieldInfo.fieldName, nestedCfg.saveToNode());  // Via interface
    }

    private static void savePolymorphicField(Object pojo, ObjectNode node, PojoReflectorCore.ORMFieldInfo fieldInfo) throws Exception {
        fieldInfo.field.setAccessible(true);
        Object polyValue = fieldInfo.field.get(pojo);

        if (polyValue == null) {
            log.warn("Polymorphic field '{}' is null, skipping", fieldInfo.fieldName);
            return;
        }

        // Create node with _type and all fields from the concrete object
        ObjectNode polyNode = ((DS_Cfg) polyValue).saveToNode();  // Via interface
        polyNode.put("_type", polyValue.getClass().getName());
        node.set(fieldInfo.fieldName, polyNode);

        log.trace("Saved polymorphic '{}' as {}", fieldInfo.fieldName, polyValue.getClass().getSimpleName());
    }

    private static void saveCollectionField(Object pojo, ObjectNode node, PojoReflectorCore.ORMFieldInfo fieldInfo) throws Exception {
        fieldInfo.field.setAccessible(true);
        Object collection = fieldInfo.field.get(pojo);

        if (collection == null) {
            return;  // Skip null collections
        }

        Class<?> elementType = PojoReflectorCore.getCollectionElementType(fieldInfo.field);
        boolean isElementCfg = elementType != null && DS_Cfg.class.isAssignableFrom(elementType);

        if (Map.class.isAssignableFrom(fieldInfo.type)) {
            saveMapField(node, fieldInfo.fieldName, (Map<?, ?>) collection, elementType, isElementCfg);
        } else if (List.class.isAssignableFrom(fieldInfo.type)) {
            saveListField(node, fieldInfo.fieldName, (List<?>) collection, elementType, isElementCfg);
        } else if (Set.class.isAssignableFrom(fieldInfo.type)) {
            saveSetField(node, fieldInfo.fieldName, (Set<?>) collection, elementType, isElementCfg);
        }
    }

    private static void saveMapField(ObjectNode parentNode, String fieldName, Map<?, ?> map,
                                     Class<?> elementType, boolean isElementCfg) {
        if (isElementCfg) {
            // Map<K, V extends DS_Cfg> stored as array
            ArrayNode arrayNode = mapper.createArrayNode();
            for (Object row : map.values()) {
                arrayNode.add(((DS_Cfg) row).saveToNode());
            }
            parentNode.set(fieldName, arrayNode);
        } else {
            // Map<K, SimpleType> stored as JSON object
            ObjectNode mapNode = mapper.createObjectNode();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey());
                addSimpleValueToNode(mapNode, key, entry.getValue(), elementType);
            }
            parentNode.set(fieldName, mapNode);
        }
        log.trace("Saved {} entries to map field '{}'", map.size(), fieldName);
    }

    private static void saveListField(ObjectNode parentNode, String fieldName, List<?> list,
                                      Class<?> elementType, boolean isElementCfg) {
        ArrayNode arrayNode = mapper.createArrayNode();

        for (Object elem : list) {
            if (isElementCfg) {
                arrayNode.add(((DS_Cfg) elem).saveToNode());
            } else {
                addSimpleValueToArray(arrayNode, elem, elementType);
            }
        }

        parentNode.set(fieldName, arrayNode);
        log.trace("Saved {} elements to list field '{}'", list.size(), fieldName);
    }

    private static void saveSetField(ObjectNode parentNode, String fieldName, Set<?> set,
                                     Class<?> elementType, boolean isElementCfg) {
        ArrayNode arrayNode = mapper.createArrayNode();

        for (Object elem : set) {
            if (isElementCfg) {
                arrayNode.add(((DS_Cfg) elem).saveToNode());
            } else {
                addSimpleValueToArray(arrayNode, elem, elementType);
            }
        }

        parentNode.set(fieldName, arrayNode);
        log.trace("Saved {} elements to set field '{}'", set.size(), fieldName);
    }

    private static void addSimpleValueToNode(ObjectNode node, String key, Object value, Class<?> type) {
        if (value == null) {
            node.putNull(key);
        } else if (type == String.class) {
            node.put(key, (String) value);
        } else if (type == Integer.class || type == int.class) {
            node.put(key, (Integer) value);
        } else if (type == Long.class || type == long.class) {
            node.put(key, (Long) value);
        } else if (type == Boolean.class || type == boolean.class) {
            node.put(key, (Boolean) value);
        } else if (type == Double.class || type == double.class) {
            node.put(key, (Double) value);
        } else if (type.isEnum()) {
            node.put(key, ((Enum<?>) value).name());
        } else {
            node.put(key, String.valueOf(value));
        }
    }

    private static void addSimpleValueToArray(ArrayNode array, Object value, Class<?> type) {
        if (value == null) {
            array.addNull();
        } else if (type == String.class) {
            array.add((String) value);
        } else if (type == Integer.class || type == int.class) {
            array.add((Integer) value);
        } else if (type == Long.class || type == long.class) {
            array.add((Long) value);
        } else if (type == Boolean.class || type == boolean.class) {
            array.add((Boolean) value);
        } else if (type == Double.class || type == double.class) {
            array.add((Double) value);
        } else if (type.isEnum()) {
            array.add(((Enum<?>) value).name());
        } else {
            array.add(String.valueOf(value));
        }
    }

    /**
     * Add a value to a JSON ObjectNode.
     */
    private static void addValueToNode(ObjectNode node, String fieldName, Object value,
                                       Class<?> type, boolean isEnum, boolean isClass) {
        if (value == null) {
            node.putNull(fieldName);
            return;
        }

        if (type == String.class) {
            node.put(fieldName, (String) value);
        } else if (type == int.class || type == Integer.class) {
            node.put(fieldName, (Integer) value);
        } else if (type == long.class || type == Long.class) {
            node.put(fieldName, (Long) value);
        } else if (type == boolean.class || type == Boolean.class) {
            node.put(fieldName, (Boolean) value);
        } else if (type == double.class || type == Double.class) {
            node.put(fieldName, (Double) value);
        } else if (isEnum) {
            node.put(fieldName, ((Enum<?>) value).name());
        } else if (isClass) {
            node.put(fieldName, ((Class<?>) value).getName());
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    /**
     * Get the file path for a settings class.
     * Checks per-class registration first, falls back to default baseDir.
     */
    private static Path getFilePath(Class<?> clazz) {
        Path directory = classDirectories.getOrDefault(clazz, baseDir);
        String fileName = PojoReflectorCore.getStorageKey(clazz) + ".json";
        return directory.resolve(fileName);
    }

    /**
     * Resolve a directory path, optionally appending an organizing class subdirectory.
     */
    private static Path resolveDirectory(Path directory, Class<?> organizingClass) {
        if (organizingClass == null) {
            return directory;
        }
        String subdir = PojoReflectorCore.getStorageKey(organizingClass);
        return directory.resolve(subdir);
    }

    /**
     * Ensure a directory exists, creating it if necessary.
     */
    private static void ensureDirectoryExists(Path directory) {
        try {
            if (!Files.exists(directory)) {
                Files.createDirectories(directory);
                log.debug("Created directory: {}", directory);
            }
        } catch (IOException e) {
            throw new CfgException("Failed to create directory: " + directory, e);
        }
    }

    /**
     * Build a key string from a POJO's @DS_Key field.
     */
    private static String buildKey(DS_Cfg pojo) {
        String keyFieldName = PojoReflectorCore.getKeyField(pojo.getClass());

        Field field = PojoReflectorCore.getField(pojo.getClass(), keyFieldName);
        if (field != null) {
            try {
                field.setAccessible(true);
                Object value = field.get(pojo);
                return value != null ? value.toString() : "null";
            } catch (IllegalAccessException e) {
                return "error";
            }
        }
        return "default";
    }

    /**
     * Read existing JSON file or create empty object.
     */
    private static ObjectNode readOrCreateObject(Path file) throws IOException {
        if (Files.exists(file)) {
            JsonNode existing = mapper.readTree(file.toFile());
            if (existing.isObject()) {
                return (ObjectNode) existing;
            }
        }
        return mapper.createObjectNode();
    }

    /**
     * Write JSON object to file with pretty-printing.
     */
    private static void writeJson(Path file, ObjectNode node) throws IOException {
        mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), node);
    }

    /**
     * Write JSON array to file with pretty-printing.
     */
    private static void writeJsonArray(Path file, ArrayNode node) throws IOException {
        mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), node);
    }
}
