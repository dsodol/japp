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
                loadFromNode(pojo, root);
            } else if (PojoReflectorCore.isSingleRecordFromMultiRow(pojo)) {
                String key = buildKey(pojo);
                JsonNode record = root.get(key);
                if (record != null && !record.isNull()) {
                    loadFromNode(pojo, record);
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
     */
    private static void loadFromNode(Object pojo, JsonNode node) {
        Class<?> clazz = pojo.getClass();
        DS_Cfg settings = (pojo instanceof DS_Cfg) ? (DS_Cfg) pojo : null;

        // Load simple fields
        for (PojoReflectorCore.FieldInfoCore field : PojoReflectorCore.getFields(clazz, settings)) {
            JsonNode valueNode = node.get(field.fieldName);

            if (valueNode == null || valueNode.isNull()) {
                continue;  // Keep POJO default
            }

            try {
                Object value = nodeToValue(valueNode, field.type, field.isEnum, field.isClass);
                field.field.setAccessible(true);
                field.field.set(pojo, value);
            } catch (Exception e) {
                log.warn("Failed to set field '{}': {}", field.fieldName, e.getMessage());
            }
        }

        // Load nested DS_Cfg fields (must be pre-initialized by user)
        for (Field nestedField : PojoReflectorCore.getNestedSettingsFields(clazz)) {
            try {
                nestedField.setAccessible(true);
                DS_Cfg nestedCfg = (DS_Cfg) nestedField.get(pojo);
                String fieldName = nestedField.getName();

                if (nestedCfg == null) {
                    log.warn("Nested DS_Cfg field '{}' is null, skipping", fieldName);
                    continue;
                }

                if (settings != null && settings.shouldFlatten(fieldName)) {
                    // Flatten: load fields with prefixed names from parent node
                    loadFlattenedFields(nestedCfg, node, fieldName + "_");
                } else {
                    // Nested: load from nested JSON object
                    JsonNode nestedNode = node.get(fieldName);
                    if (nestedNode != null && !nestedNode.isNull()) {
                        loadFromNode(nestedCfg, nestedNode);
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to load nested DS_Cfg field '{}': {}", nestedField.getName(), e.getMessage());
            }
        }

        // Load separate DS_Cfg fields (own file, cascade)
        for (Field sepField : PojoReflectorCore.getSeparateSettingsFields(clazz)) {
            try {
                sepField.setAccessible(true);
                DS_Cfg separateCfg = (DS_Cfg) sepField.get(pojo);

                if (separateCfg == null) {
                    log.warn("Separate DS_Cfg field '{}' is null, skipping", sepField.getName());
                    continue;
                }

                load(separateCfg);  // Recursive: loads from its own file
            } catch (Exception e) {
                log.warn("Failed to load separate DS_Cfg field '{}': {}", sepField.getName(), e.getMessage());
            }
        }
    }

    /**
     * Load fields with a prefix from a parent JSON node (flattened storage).
     */
    private static void loadFlattenedFields(DS_Cfg pojo, JsonNode parentNode, String prefix) {
        Class<?> clazz = pojo.getClass();

        for (PojoReflectorCore.FieldInfoCore field : PojoReflectorCore.getFields(clazz, pojo)) {
            String prefixedName = prefix + field.fieldName;
            JsonNode valueNode = parentNode.get(prefixedName);

            if (valueNode == null || valueNode.isNull()) {
                continue;
            }

            try {
                Object value = nodeToValue(valueNode, field.type, field.isEnum, field.isClass);
                field.field.setAccessible(true);
                field.field.set(pojo, value);
            } catch (Exception e) {
                log.warn("Failed to set flattened field '{}': {}", prefixedName, e.getMessage());
            }
        }

        // Recursively handle nested DS_Cfg within the flattened structure (must be pre-initialized)
        for (Field nestedField : PojoReflectorCore.getNestedSettingsFields(clazz)) {
            try {
                nestedField.setAccessible(true);
                DS_Cfg nestedCfg = (DS_Cfg) nestedField.get(pojo);
                String fieldName = nestedField.getName();

                if (nestedCfg == null) {
                    log.warn("Nested DS_Cfg field '{}' is null, skipping", fieldName);
                    continue;
                }

                if (pojo.shouldFlatten(fieldName)) {
                    loadFlattenedFields(nestedCfg, parentNode, prefix + fieldName + "_");
                } else {
                    JsonNode nestedNode = parentNode.get(prefix + fieldName);
                    if (nestedNode != null && !nestedNode.isNull()) {
                        loadFromNode(nestedCfg, nestedNode);
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to load nested flattened field '{}': {}", nestedField.getName(), e.getMessage());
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
                loadFromNode(row, rowNode);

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
                log.warn("Failed to load collection row: {}", e.getMessage());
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
                ObjectNode root = pojoToNode(pojo);
                writeJson(file, root);

            } else if (PojoReflectorCore.isSingleRecordFromMultiRow(pojo)) {
                // Read existing, merge, write
                ObjectNode root = readOrCreateObject(file);
                String key = buildKey(pojo);
                root.set(key, pojoToNode(pojo));
                writeJson(file, root);

            } else if (PojoReflectorCore.isMultiRowCollection(pojo)) {
                saveCollection(pojo, file);
            }

            log.trace("Saved {} to {}", pojo.getClass().getSimpleName(), file.getFileName());

        } catch (IOException e) {
            throw new CfgException("Failed to save " + pojo.getClass().getSimpleName(), e);
        }

        // Cascade save separate DS_Cfg fields (outside try-catch, each saves to own file)
        for (Field sepField : PojoReflectorCore.getSeparateSettingsFields(pojo.getClass())) {
            try {
                sepField.setAccessible(true);
                DS_Cfg separateCfg = (DS_Cfg) sepField.get(pojo);

                if (separateCfg == null) {
                    log.warn("Separate DS_Cfg field '{}' is null, skipping save", sepField.getName());
                    continue;
                }

                save(separateCfg);  // Recursive: saves to its own file
            } catch (Exception e) {
                log.warn("Failed to save separate DS_Cfg field '{}': {}", sepField.getName(), e.getMessage());
            }
        }
    }

    /**
     * Convert a POJO to a JSON ObjectNode.
     */
    private static ObjectNode pojoToNode(Object pojo) {
        ObjectNode node = mapper.createObjectNode();
        Class<?> clazz = pojo.getClass();
        DS_Cfg settings = (pojo instanceof DS_Cfg) ? (DS_Cfg) pojo : null;

        // Add simple fields
        for (PojoReflectorCore.FieldInfoCore field : PojoReflectorCore.getFields(clazz, settings)) {
            try {
                field.field.setAccessible(true);
                Object value = field.field.get(pojo);
                addValueToNode(node, field.fieldName, value, field.type, field.isEnum, field.isClass);
            } catch (IllegalAccessException e) {
                log.warn("Failed to get field '{}': {}", field.fieldName, e.getMessage());
            }
        }

        // Add nested DS_Cfg fields
        for (Field nestedField : PojoReflectorCore.getNestedSettingsFields(clazz)) {
            try {
                nestedField.setAccessible(true);
                DS_Cfg nestedCfg = (DS_Cfg) nestedField.get(pojo);
                String fieldName = nestedField.getName();

                if (nestedCfg == null) {
                    log.warn("Nested DS_Cfg field '{}' is null, skipping", fieldName);
                    continue;
                }

                if (settings != null && settings.shouldFlatten(fieldName)) {
                    // Flatten: add fields with prefixed names to parent node
                    addFlattenedFields(node, nestedCfg, fieldName + "_");
                } else {
                    // Nested: add as nested JSON object
                    node.set(fieldName, pojoToNode(nestedCfg));
                }
            } catch (IllegalAccessException e) {
                log.warn("Failed to get nested DS_Cfg field '{}': {}", nestedField.getName(), e.getMessage());
            }
        }

        return node;
    }

    /**
     * Add fields with a prefix to a parent JSON node (flattened storage).
     */
    private static void addFlattenedFields(ObjectNode parentNode, DS_Cfg pojo, String prefix) {
        Class<?> clazz = pojo.getClass();

        for (PojoReflectorCore.FieldInfoCore field : PojoReflectorCore.getFields(clazz, pojo)) {
            try {
                field.field.setAccessible(true);
                Object value = field.field.get(pojo);
                String prefixedName = prefix + field.fieldName;
                addValueToNode(parentNode, prefixedName, value, field.type, field.isEnum, field.isClass);
            } catch (IllegalAccessException e) {
                log.warn("Failed to get flattened field '{}': {}", prefix + field.fieldName, e.getMessage());
            }
        }

        // Recursively handle nested DS_Cfg within the flattened structure
        for (Field nestedField : PojoReflectorCore.getNestedSettingsFields(clazz)) {
            try {
                nestedField.setAccessible(true);
                DS_Cfg nestedCfg = (DS_Cfg) nestedField.get(pojo);
                String fieldName = nestedField.getName();

                if (nestedCfg == null) {
                    log.warn("Nested DS_Cfg field '{}' is null, skipping", fieldName);
                    continue;
                }

                if (pojo.shouldFlatten(fieldName)) {
                    addFlattenedFields(parentNode, nestedCfg, prefix + fieldName + "_");
                } else {
                    parentNode.set(prefix + fieldName, pojoToNode(nestedCfg));
                }
            } catch (IllegalAccessException e) {
                log.warn("Failed to get nested flattened field '{}': {}", nestedField.getName(), e.getMessage());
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
            root.add(pojoToNode(row));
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
