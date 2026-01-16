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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * JSON-based persistence backend for configuration POJOs.
 *
 * <p>POJOs implement {@link DS_SingleRowCfg}, {@link DS_SingleRecordFromMultiRow},
 * or {@link DS_MultiRowCollection} — no Jackson annotations required.
 *
 * <h2>How It Works</h2>
 * <p>Jackson is used <b>only as a JSON parser</b> — {@code readTree()} and {@code writeValue()}.
 * All POJO↔JSON mapping is done manually via reflection.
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
 *   <tr><td>{@link DS_MultiRowCollection}</td><td>{@code [ { ... }, { ... } ]}</td></tr>
 * </table>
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
            } else if (PojoReflectorCore.isMultiRowCollection(pojo)) {
                loadCollection(pojo, root);
            }

            log.trace("Loaded {} from {}", pojo.getClass().getSimpleName(), file.getFileName());
            return pojo;

        } catch (IOException e) {
            throw new CfgException("Failed to load " + pojo.getClass().getSimpleName(), e);
        }
    }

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
        DS_Cfg settings = (pojo instanceof DS_Cfg) ? (DS_Cfg) pojo : null;
        log.trace("loadFromNode: {} ({} fields)", clazz.getSimpleName(),
            PojoReflectorCore.getAllORMFields(clazz).size());

        for (PojoReflectorCore.ORMFieldInfo fieldInfo : PojoReflectorCore.getAllORMFields(clazz)) {
            try {
                switch (fieldInfo.category) {
                    case SIMPLE -> loadSimpleField(pojo, node, fieldInfo);
                    case NESTED -> loadNestedField(pojo, node, fieldInfo, settings);
                    case SEPARATE -> loadSeparateField(pojo, fieldInfo);
                    case POLYMORPHIC -> loadPolymorphicField(pojo, node, fieldInfo, parentPojo);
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

    private static void loadNestedField(Object pojo, JsonNode node, PojoReflectorCore.ORMFieldInfo fieldInfo, DS_Cfg settings) throws Exception {
        fieldInfo.field.setAccessible(true);
        DS_Cfg nestedCfg = (DS_Cfg) fieldInfo.field.get(pojo);

        if (nestedCfg == null) {
            log.warn("Nested field '{}' is null, skipping", fieldInfo.fieldName);
            return;
        }

        if (settings != null && settings.shouldFlattenORMFiled(fieldInfo.fieldName)) {
            loadFlattenedFields(nestedCfg, node, fieldInfo.fieldName + "_");
        } else {
            JsonNode nestedNode = node.get(fieldInfo.fieldName);
            if (nestedNode != null && !nestedNode.isNull()) {
                nestedCfg.loadFromNode(nestedNode, pojo);  // Via interface
            }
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

    /**
     * Load fields with a prefix from a parent JSON node (flattened storage).
     * Single-pass traversal.
     */
    private static void loadFlattenedFields(DS_Cfg pojo, JsonNode parentNode, String prefix) {
        for (PojoReflectorCore.ORMFieldInfo fieldInfo : PojoReflectorCore.getAllORMFields(pojo.getClass())) {
            try {
                switch (fieldInfo.category) {
                    case SIMPLE -> {
                        String prefixedName = prefix + fieldInfo.fieldName;
                        JsonNode valueNode = parentNode.get(prefixedName);
                        if (valueNode != null && !valueNode.isNull()) {
                            Object value = nodeToValue(valueNode, fieldInfo.type, fieldInfo.isEnum, fieldInfo.isClass);
                            fieldInfo.field.setAccessible(true);
                            fieldInfo.field.set(pojo, value);
                        }
                    }
                    case NESTED -> {
                        fieldInfo.field.setAccessible(true);
                        DS_Cfg nestedCfg = (DS_Cfg) fieldInfo.field.get(pojo);
                        if (nestedCfg == null) continue;

                        if (pojo.shouldFlattenORMFiled(fieldInfo.fieldName)) {
                            loadFlattenedFields(nestedCfg, parentNode, prefix + fieldInfo.fieldName + "_");
                        } else {
                            JsonNode nestedNode = parentNode.get(prefix + fieldInfo.fieldName);
                            if (nestedNode != null && !nestedNode.isNull()) {
                                nestedCfg.loadFromNode(nestedNode, pojo);  // Via interface
                            }
                        }
                    }
                    case SEPARATE, POLYMORPHIC -> {
                        // Not supported in flattened mode
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to load flattened field '{}': {}", fieldInfo.fieldName, e.getMessage());
            }
        }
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

    /**
     * Load a collection from JSON array into Map (DS_MultiRowCollection).
     */
    private static void loadCollection(DS_Cfg pojo, JsonNode root) {
        Class<?> pojoClass = pojo.getClass();
        Class<?> rowClass = PojoReflectorCore.getRowClass(pojoClass);
        String collectionFieldName = PojoReflectorCore.getCollectionField(pojoClass);
        String keyFieldName = PojoReflectorCore.getKeyField(rowClass);

        Map<Object, Object> rowMap = new LinkedHashMap<>();

        // Expect JSON array
        if (!root.isArray()) {
            log.warn("Expected JSON array for collection, got: {}", root.getNodeType());
            return;
        }

        for (JsonNode rowNode : root) {
            try {
                Object row = rowClass.getDeclaredConstructor().newInstance();

                // Load all fields from JSON (including key field)
                if (row instanceof DS_Cfg dsCfgRow) {
                    dsCfgRow.loadFromNode(rowNode, pojo);  // Via interface
                } else {
                    loadObjectFromNode(row, rowNode, pojo);  // Direct for non-DS_Cfg
                }

                // Extract key from the loaded row
                Field keyField = PojoReflectorCore.getField(rowClass, keyFieldName);
                if (keyField != null) {
                    keyField.setAccessible(true);
                    Object keyValue = keyField.get(row);
                    rowMap.put(keyValue, row);
                } else {
                    log.warn("Key field '{}' not found in {}", keyFieldName, rowClass.getSimpleName());
                }
            } catch (Exception e) {
                log.error("Failed to load collection row: {}", e.getMessage());
            }
        }

        // Set the map to the collection field
        try {
            Field collectionField = PojoReflectorCore.findField(pojo.getClass(), collectionFieldName);
            collectionField.setAccessible(true);
            collectionField.set(pojo, rowMap);
            log.trace("Loaded {} rows into collection '{}'", rowMap.size(), collectionFieldName);
        } catch (Exception e) {
            throw new CfgException("Failed to set collection field '" + collectionFieldName + "'", e);
        }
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

            } else if (PojoReflectorCore.isMultiRowCollection(pojo)) {
                saveCollection(pojo, file);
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
        DS_Cfg settings = (pojo instanceof DS_Cfg) ? (DS_Cfg) pojo : null;

        for (PojoReflectorCore.ORMFieldInfo fieldInfo : PojoReflectorCore.getAllORMFields(clazz)) {
            try {
                switch (fieldInfo.category) {
                    case SIMPLE -> saveSimpleField(pojo, node, fieldInfo);
                    case NESTED -> saveNestedField(pojo, node, fieldInfo, settings);
                    case SEPARATE -> { /* Separate fields saved via cascade in save() */ }
                    case POLYMORPHIC -> savePolymorphicField(pojo, node, fieldInfo);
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

    private static void saveNestedField(Object pojo, ObjectNode node, PojoReflectorCore.ORMFieldInfo fieldInfo, DS_Cfg settings) throws Exception {
        fieldInfo.field.setAccessible(true);
        DS_Cfg nestedCfg = (DS_Cfg) fieldInfo.field.get(pojo);

        if (nestedCfg == null) {
            log.warn("Nested field '{}' is null, skipping", fieldInfo.fieldName);
            return;
        }

        if (settings != null && settings.shouldFlattenORMFiled(fieldInfo.fieldName)) {
            addFlattenedFields(node, nestedCfg, fieldInfo.fieldName + "_");
        } else {
            node.set(fieldInfo.fieldName, nestedCfg.saveToNode());  // Via interface
        }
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

    /**
     * Add fields with a prefix to a parent JSON node (flattened storage).
     * Single-pass traversal.
     */
    private static void addFlattenedFields(ObjectNode parentNode, DS_Cfg pojo, String prefix) {
        for (PojoReflectorCore.ORMFieldInfo fieldInfo : PojoReflectorCore.getAllORMFields(pojo.getClass())) {
            try {
                switch (fieldInfo.category) {
                    case SIMPLE -> {
                        fieldInfo.field.setAccessible(true);
                        Object value = fieldInfo.field.get(pojo);
                        String prefixedName = prefix + fieldInfo.fieldName;
                        addValueToNode(parentNode, prefixedName, value, fieldInfo.type, fieldInfo.isEnum, fieldInfo.isClass);
                    }
                    case NESTED -> {
                        fieldInfo.field.setAccessible(true);
                        DS_Cfg nestedCfg = (DS_Cfg) fieldInfo.field.get(pojo);
                        if (nestedCfg == null) continue;

                        if (pojo.shouldFlattenORMFiled(fieldInfo.fieldName)) {
                            addFlattenedFields(parentNode, nestedCfg, prefix + fieldInfo.fieldName + "_");
                        } else {
                            parentNode.set(prefix + fieldInfo.fieldName, nestedCfg.saveToNode());  // Via interface
                        }
                    }
                    case SEPARATE, POLYMORPHIC -> {
                        // Not supported in flattened mode
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to save flattened field '{}': {}", fieldInfo.fieldName, e.getMessage());
            }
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

    /**
     * Save a collection to JSON array (DS_MultiRowCollection).
     */
    @SuppressWarnings("unchecked")
    private static void saveCollection(DS_Cfg pojo, Path file) throws IOException {
        String collectionFieldName = PojoReflectorCore.getCollectionField(pojo.getClass());

        // Get the map
        Map<?, ?> rowMap;
        try {
            Field collectionField = PojoReflectorCore.findField(pojo.getClass(), collectionFieldName);
            collectionField.setAccessible(true);
            rowMap = (Map<?, ?>) collectionField.get(pojo);
        } catch (Exception e) {
            throw new CfgException("Failed to get collection field '" + collectionFieldName + "'", e);
        }

        if (rowMap == null) {
            rowMap = Map.of();
        }

        // Build JSON array from map values
        ArrayNode root = mapper.createArrayNode();

        for (Object row : rowMap.values()) {
            if (row instanceof DS_Cfg dsCfgRow) {
                root.add(dsCfgRow.saveToNode());  // Via interface
            } else {
                root.add(objectToNode(row));  // Direct for non-DS_Cfg
            }
        }

        writeJsonArray(file, root);
        log.trace("Saved {} rows to collection", rowMap.size());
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
