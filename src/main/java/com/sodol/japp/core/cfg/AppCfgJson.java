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
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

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
 * <h2>Collections</h2>
 * <p>Use {@code load()} and {@code save()} with explicit element class:
 * <pre>{@code
 * Map<String, MyRow> map = new LinkedHashMap<>();
 * AppCfgJson.load(map, MyRow.class);
 * AppCfgJson.save(map, MyRow.class);
 * }</pre>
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
 * // 3. Collections (element class required)
 * Map<String, MyRow> map = new LinkedHashMap<>();
 * AppCfgJson.load(map, MyRow.class);
 * AppCfgJson.save(map, MyRow.class);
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
     * Create an empty ObjectNode.
     * Utility for frames that don't implement DS_Cfg.
     */
    public static ObjectNode createEmptyNode() {
        return mapper.createObjectNode();
    }

    /**
     * Guard method: throws if not initialized.
     */
    private static void ensureInitialized() {
        if (baseDir == null) {
            throw new CfgException("AppCfgJson not initialized. Call init() first.");
        }
    }

    /**
     * Guard method: throws if row class has no @DS_Key field.
     */
    private static void ensureHasKeyField(Class<?> rowClass, String context) {
        if (!PojoReflectorCore.hasKeyField(rowClass)) {
            throw new CfgException(context + " requires @DS_Key in row class: " + rowClass.getName());
        }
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
        ensureInitialized();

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

            log.debug("Loaded {} from {}", pojo.getClass().getSimpleName(), file.getFileName());
            return pojo;

        } catch (IOException e) {
            throw new CfgException("Failed to load " + pojo.getClass().getSimpleName(), e);
        }
    }

    /**
     * Load settings from explicit JSON file path into POJO.
     *
     * @param pojo Settings POJO instance with defaults set in constructor
     * @param filePath Explicit file path to load from
     * @return The same instance, populated with JSON values
     */
    public static synchronized <T extends DS_Cfg> T load(T pojo, Path filePath) {
        try {
            if (!Files.exists(filePath)) {
                log.trace("File does not exist, using defaults: {}", filePath);
                return pojo;
            }

            JsonNode root = mapper.readTree(filePath.toFile());
            loadObjectFromNode(pojo, root, null);

            log.debug("Loaded {} from {}", pojo.getClass().getSimpleName(), filePath.getFileName());
            return pojo;

        } catch (IOException e) {
            throw new CfgException("Failed to load " + pojo.getClass().getSimpleName(), e);
        }
    }

    /**
     * Load data from JSON file into a collection.
     * The collection is populated in place.
     *
     * @param target Map, List, or Set to populate
     * @param elementClass The DS_Cfg element type to instantiate
     */
    @SuppressWarnings("unchecked")
    public static synchronized void load(Object target, Class<? extends DS_Cfg> elementClass) {
        ensureInitialized();

        Path file = getFilePath(elementClass);
        if (!Files.exists(file)) {
            log.trace("Collection file does not exist, keeping empty: {}", file);
            return;
        }

        try {
            JsonNode root = mapper.readTree(file.toFile());
            if (!root.isArray()) {
                log.warn("Expected JSON array for collection, got: {}", root.getNodeType());
                return;
            }

            if (target instanceof Map map) {
                loadIntoMap(map, root, elementClass);
            } else if (target instanceof List list) {
                loadIntoList(list, root, elementClass);
            } else if (target instanceof Set set) {
                loadIntoSet(set, root, elementClass);
            } else {
                throw new CfgException("Unsupported collection type: " + target.getClass().getName());
            }

            log.debug("Loaded collection from {}", file.getFileName());

        } catch (IOException e) {
            throw new CfgException("Failed to load collection " + elementClass.getSimpleName(), e);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void loadIntoMap(Map map, JsonNode root, Class<? extends DS_Cfg> elementClass) {
        if (!PojoReflectorCore.hasKeyField(elementClass)) {
            throw new CfgException("Map requires @DS_Key in element type: " + elementClass.getName());
        }
        String keyFieldName = PojoReflectorCore.getKeyField(elementClass);

        for (JsonNode rowNode : root) {
            try {
                DS_Cfg row = elementClass.getDeclaredConstructor().newInstance();
                row.loadFromNode(rowNode, null);

                Field keyField = PojoReflectorCore.getField(elementClass, keyFieldName);
                keyField.setAccessible(true);
                Object keyValue = keyField.get(row);
                map.put(keyValue, row);
            } catch (Exception e) {
                throw new CfgException("Failed to instantiate " + elementClass.getSimpleName(), e);
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void loadIntoList(List list, JsonNode root, Class<? extends DS_Cfg> elementClass) {
        for (JsonNode rowNode : root) {
            try {
                DS_Cfg row = elementClass.getDeclaredConstructor().newInstance();
                row.loadFromNode(rowNode, null);
                list.add(row);
            } catch (Exception e) {
                throw new CfgException("Failed to instantiate " + elementClass.getSimpleName(), e);
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void loadIntoSet(Set set, JsonNode root, Class<? extends DS_Cfg> elementClass) {
        for (JsonNode rowNode : root) {
            try {
                DS_Cfg row = elementClass.getDeclaredConstructor().newInstance();
                row.loadFromNode(rowNode, null);
                set.add(row);
            } catch (Exception e) {
                throw new CfgException("Failed to instantiate " + elementClass.getSimpleName(), e);
            }
        }
    }

    /**
     * Load data from explicit JSON file path into a collection.
     * The collection is populated in place.
     *
     * @param target Map, List, or Set to populate
     * @param elementClass The DS_Cfg element type to instantiate
     * @param filePath Explicit file path to load from
     */
    @SuppressWarnings("unchecked")
    public static synchronized void load(Object target, Class<? extends DS_Cfg> elementClass, Path filePath) {
        if (!Files.exists(filePath)) {
            log.trace("Collection file does not exist, keeping empty: {}", filePath);
            return;
        }

        try {
            JsonNode root = mapper.readTree(filePath.toFile());
            if (!root.isArray()) {
                log.warn("Expected JSON array for collection, got: {}", root.getNodeType());
                return;
            }

            if (target instanceof Map map) {
                loadIntoMap(map, root, elementClass);
            } else if (target instanceof List list) {
                loadIntoList(list, root, elementClass);
            } else if (target instanceof Set set) {
                loadIntoSet(set, root, elementClass);
            } else {
                throw new CfgException("Unsupported collection type: " + target.getClass().getName());
            }

            log.debug("Loaded collection from {}", filePath.getFileName());

        } catch (IOException e) {
            throw new CfgException("Failed to load collection " + elementClass.getSimpleName(), e);
        }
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

    private static void loadCollectionField(Object pojo, JsonNode node, PojoReflectorCore.ORMFieldInfo fieldInfo) throws Exception {
        JsonNode collectionNode = node.get(fieldInfo.fieldName);
        if (collectionNode == null || collectionNode.isNull()) {
            return;  // Keep POJO default
        }

        Class<?> elementType = fieldInfo.elementClass;
        if (elementType == null) {
            throw new CfgException("Collection field '" + fieldInfo.fieldName +
                "' requires @DS_ORM(elementClass = ...) annotation");
        }
        fieldInfo.field.setAccessible(true);

        if (Map.class.isAssignableFrom(fieldInfo.type)) {
            loadMapField(pojo, fieldInfo, collectionNode, elementType);
        } else if (List.class.isAssignableFrom(fieldInfo.type)) {
            loadIterableField(pojo, fieldInfo, collectionNode, elementType, ArrayList::new, false);
        } else if (Set.class.isAssignableFrom(fieldInfo.type)) {
            loadIterableField(pojo, fieldInfo, collectionNode, elementType, LinkedHashSet::new, true);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void loadMapField(Object pojo, PojoReflectorCore.ORMFieldInfo fieldInfo,
                                     JsonNode collectionNode, Class<?> elementType) throws Exception {
        if (!collectionNode.isArray()) {
            log.warn("Expected JSON array for Map field '{}', got: {}",
                    fieldInfo.fieldName, collectionNode.getNodeType());
            return;
        }
        if (!PojoReflectorCore.hasKeyField(elementType)) {
            throw new CfgException("Map field '" + fieldInfo.fieldName +
                    "' requires @DS_Key in element type: " + elementType.getName());
        }

        Map map = new LinkedHashMap<>();
        String keyFieldName = PojoReflectorCore.getKeyField(elementType);

        for (JsonNode rowNode : collectionNode) {
            DS_Cfg row = (DS_Cfg) elementType.getDeclaredConstructor().newInstance();
            row.loadFromNode(rowNode, pojo);

            Field keyField = PojoReflectorCore.getField(elementType, keyFieldName);
            keyField.setAccessible(true);
            Object keyValue = keyField.get(row);
            map.put(keyValue, row);
        }

        fieldInfo.field.set(pojo, map);
        log.trace("Loaded {} entries into map field '{}'", map.size(), fieldInfo.fieldName);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void loadIterableField(Object pojo, PojoReflectorCore.ORMFieldInfo fieldInfo,
                                          JsonNode collectionNode, Class<?> elementType,
                                          Supplier<? extends Collection> collectionFactory,
                                          boolean requiresKey) throws Exception {
        if (!collectionNode.isArray()) {
            log.warn("Expected JSON array for collection field '{}', got: {}",
                    fieldInfo.fieldName, collectionNode.getNodeType());
            return;
        }
        if (requiresKey && !PojoReflectorCore.hasKeyField(elementType)) {
            throw new CfgException("Set field '" + fieldInfo.fieldName +
                    "' requires @DS_Key in element type: " + elementType.getName());
        }

        Collection collection = collectionFactory.get();
        for (JsonNode elemNode : collectionNode) {
            DS_Cfg row = (DS_Cfg) elementType.getDeclaredConstructor().newInstance();
            row.loadFromNode(elemNode, pojo);
            collection.add(row);
        }

        fieldInfo.field.set(pojo, collection);
        log.trace("Loaded {} elements into collection field '{}'", collection.size(), fieldInfo.fieldName);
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
        if (type == Path.class) {
            String s = node.asText();
            return (s != null && !s.isEmpty()) ? Path.of(s) : null;
        }
        if (type == ObjectNode.class) {
            return node.isObject() ? (ObjectNode) node : null;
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
     * Save a POJO to JSON file.
     *
     * @param pojo DS_Cfg POJO instance to save
     */
    public static synchronized void save(DS_Cfg pojo) {
        ensureInitialized();
        savePojo(pojo);
    }

    /**
     * Save a POJO to explicit JSON file path.
     *
     * @param pojo DS_Cfg POJO instance to save
     * @param filePath Explicit file path to save to
     */
    public static synchronized void save(DS_Cfg pojo, Path filePath) {
        try {
            ensureDirectoryExists(filePath.getParent());
            ObjectNode root = objectToNode(pojo);
            writeJson(filePath, root);
            log.debug("Saved {} to {}", pojo.getClass().getSimpleName(), filePath.getFileName());
        } catch (IOException e) {
            throw new CfgException("Failed to save " + pojo.getClass().getSimpleName(), e);
        }
    }

    /**
     * Save a collection to JSON file.
     * Element class must be provided explicitly.
     *
     * @param collection Map, List, or Set of DS_Cfg elements
     * @param elementClass The element type (for file naming)
     */
    public static synchronized void save(Object collection, Class<? extends DS_Cfg> elementClass) {
        ensureInitialized();

        if (collection instanceof Map<?, ?> map) {
            saveCollection(map.values(), elementClass);
        } else if (collection instanceof List<?> list) {
            saveCollection(list, elementClass);
        } else if (collection instanceof Set<?> set) {
            saveCollection(set, elementClass);
        } else {
            throw new CfgException("Expected collection (Map, List, Set), got: " + collection.getClass().getName());
        }
    }

    /**
     * Save a collection to explicit JSON file path.
     *
     * @param collection Map, List, or Set of DS_Cfg elements
     * @param elementClass The element type (for logging)
     * @param filePath Explicit file path to save to
     */
    public static synchronized void save(Object collection, Class<? extends DS_Cfg> elementClass, Path filePath) {
        Collection<?> items;
        if (collection instanceof Map<?, ?> map) {
            items = map.values();
        } else if (collection instanceof List<?> list) {
            items = list;
        } else if (collection instanceof Set<?> set) {
            items = set;
        } else {
            throw new CfgException("Expected collection (Map, List, Set), got: " + collection.getClass().getName());
        }

        try {
            ensureDirectoryExists(filePath.getParent());

            ArrayNode root = mapper.createArrayNode();
            for (Object row : items) {
                root.add(((DS_Cfg) row).saveToNode());
            }

            writeJsonArray(filePath, root);
            log.debug("Saved {} rows to {}", items.size(), filePath.getFileName());

        } catch (IOException e) {
            throw new CfgException("Failed to save collection " + elementClass.getSimpleName(), e);
        }
    }

    private static void savePojo(DS_Cfg pojo) {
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

            log.debug("Saved {} to {}", pojo.getClass().getSimpleName(), file.getFileName());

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

    private static void saveCollection(Collection<?> collection, Class<?> elementClass) {
        try {
            Path file = getFilePath(elementClass);
            ensureDirectoryExists(file.getParent());

            ArrayNode root = mapper.createArrayNode();
            for (Object row : collection) {
                root.add(((DS_Cfg) row).saveToNode());
            }

            writeJsonArray(file, root);
            log.debug("Saved {} rows to {}", collection.size(), file.getFileName());

        } catch (IOException e) {
            throw new CfgException("Failed to save collection " + elementClass.getSimpleName(), e);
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

        if (Map.class.isAssignableFrom(fieldInfo.type)) {
            saveMapField(node, fieldInfo.fieldName, (Map<?, ?>) collection);
        } else if (List.class.isAssignableFrom(fieldInfo.type) || Set.class.isAssignableFrom(fieldInfo.type)) {
            saveIterableField(node, fieldInfo.fieldName, (Collection<?>) collection);
        }
    }

    private static void saveMapField(ObjectNode parentNode, String fieldName, Map<?, ?> map) {
        ArrayNode arrayNode = mapper.createArrayNode();
        for (Object row : map.values()) {
            arrayNode.add(((DS_Cfg) row).saveToNode());
        }
        parentNode.set(fieldName, arrayNode);
        log.trace("Saved {} entries to map field '{}'", map.size(), fieldName);
    }

    private static void saveIterableField(ObjectNode parentNode, String fieldName, Collection<?> collection) {
        ArrayNode arrayNode = mapper.createArrayNode();
        for (Object elem : collection) {
            arrayNode.add(((DS_Cfg) elem).saveToNode());
        }
        parentNode.set(fieldName, arrayNode);
        log.trace("Saved {} elements to collection field '{}'", collection.size(), fieldName);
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
        } else if (type == Path.class) {
            node.put(fieldName, ((Path) value).toString());
        } else if (ObjectNode.class.isAssignableFrom(type)) {
            node.set(fieldName, (ObjectNode) value);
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
