package com.sodol.dscw.settings2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * JSON-based persistence backend for settings POJOs.
 *
 * <p>Uses the same POJO structure as {@link AppSettings2} (SQLite backend).
 * POJOs implement {@link DS_SingleRowSettings}, {@link DS_SingleRecordFromMultiRow},
 * or {@link DS_MultiRowCollection} — no Jackson annotations required.
 *
 * <h2>How It Works</h2>
 * <p>Jackson is used <b>only as a JSON parser</b> — {@code readTree()} and {@code writeValue()}.
 * All POJO↔JSON mapping is done manually via reflection, exactly like {@link AppSettings2}
 * does for SQLite.
 *
 * <h2>File Layout</h2>
 * <p>One JSON file per POJO class:
 * <pre>{@code
 * {baseDir}/{FQCN_with_underscores}.json
 * Example: data_runtime/com_sodol_dscw_MySettings.json
 * }</pre>
 *
 * <h2>JSON Structure by Interface</h2>
 * <table border="1">
 *   <tr><th>Interface</th><th>JSON Structure</th></tr>
 *   <tr><td>{@link DS_SingleRowSettings}</td><td>{@code { "field1": val, "nested": { "x": 1 } }}</td></tr>
 *   <tr><td>{@link DS_SingleRecordFromMultiRow}</td><td>{@code { "key1": { ... }, "key2": { ... } }}</td></tr>
 *   <tr><td>{@link DS_MultiRowCollection}</td><td>{@code { "key1": { ... }, "key2": { ... } }}</td></tr>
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
 * AppSettingsJson.init(Path.of("data_runtime"));
 *
 * // 2. Load/save throughout app lifetime
 * MySettings s = AppSettingsJson.load(new MySettings());
 * s.setValue("foo");
 * AppSettingsJson.save(s);
 * }</pre>
 *
 * @see AppSettings2 SQLite backend (same POJO structure)
 * @see PojoReflectorCore Shared reflection utilities
 */
public class AppSettingsJson {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final ObjectMapper mapper = new ObjectMapper();
    private static Path baseDir;

    // =========================================================================
    // Lifecycle
    // =========================================================================

    /**
     * Initialize the JSON settings backend.
     *
     * @param directory Base directory for JSON files (e.g., data_runtime/)
     */
    public static synchronized void init(Path directory) {
        if (baseDir != null) {
            throw new IllegalStateException("AppSettingsJson already initialized. Call close() first.");
        }

        baseDir = directory;
        log.info("AppSettingsJson initialized with directory: {}", directory);

        // Ensure directory exists
        try {
            if (!Files.exists(directory)) {
                Files.createDirectories(directory);
                log.debug("Created directory: {}", directory);
            }
        } catch (IOException e) {
            throw new Settings2Exception("Failed to create settings directory", e);
        }
    }

    /**
     * Close the JSON settings backend.
     */
    public static synchronized void close() {
        baseDir = null;
        log.info("AppSettingsJson closed.");
    }

    /**
     * Check if initialized.
     */
    public static synchronized boolean isInitialized() {
        return baseDir != null;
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
    public static synchronized <T extends DS_Settings> T load(T pojo) {
        if (baseDir == null) {
            throw new Settings2Exception("AppSettingsJson not initialized. Call init() first.");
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

            // Load nested DS_Settings recursively
            loadNestedSettings(pojo);

            log.trace("Loaded {} from {}", pojo.getClass().getSimpleName(), file.getFileName());
            return pojo;

        } catch (IOException e) {
            throw new Settings2Exception("Failed to load " + pojo.getClass().getSimpleName(), e);
        }
    }

    /**
     * Load field values from a JSON node into a POJO.
     */
    private static void loadFromNode(Object pojo, JsonNode node) {
        Class<?> clazz = pojo.getClass();
        DS_Settings settings = (pojo instanceof DS_Settings) ? (DS_Settings) pojo : null;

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

        // Load nested POJOs (non-DS_Settings)
        for (Field nestedField : PojoReflectorCore.getNestedPojoFields(clazz)) {
            JsonNode nestedNode = node.get(nestedField.getName());
            if (nestedNode == null || nestedNode.isNull()) {
                continue;
            }

            try {
                nestedField.setAccessible(true);
                Object nestedPojo = nestedField.get(pojo);
                if (nestedPojo == null) {
                    nestedPojo = nestedField.getType().getDeclaredConstructor().newInstance();
                    nestedField.set(pojo, nestedPojo);
                }
                loadFromNode(nestedPojo, nestedNode);
            } catch (Exception e) {
                log.warn("Failed to load nested field '{}': {}", nestedField.getName(), e.getMessage());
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
                throw new Settings2Exception("Cannot load class: " + node.asText(), e);
            }
        }

        return null;
    }

    /**
     * Load a collection from JSON (DS_MultiRowCollection).
     */
    @SuppressWarnings("unchecked")
    private static void loadCollection(DS_Settings pojo, JsonNode root) {
        DS_MultiRowCollection collection = (DS_MultiRowCollection) pojo;
        Class<?> rowClass = collection.getRowClass();
        String collectionFieldName = collection.getCollectionField();
        String[] keyFields = collection.getKeyFields();

        List<Object> rows = new ArrayList<>();

        Iterator<String> fieldNames = root.fieldNames();
        while (fieldNames.hasNext()) {
            String key = fieldNames.next();
            JsonNode rowNode = root.get(key);

            try {
                Object row = rowClass.getDeclaredConstructor().newInstance();

                // Set key field(s) from the JSON key
                if (keyFields != null && keyFields.length == 1) {
                    Field keyField = PojoReflectorCore.getField(rowClass, keyFields[0]);
                    if (keyField != null) {
                        keyField.setAccessible(true);
                        Object keyValue = convertKeyValue(key, keyField.getType());
                        keyField.set(row, keyValue);
                    }
                }

                // Load remaining fields from JSON object
                loadFromNode(row, rowNode);
                rows.add(row);

            } catch (Exception e) {
                log.warn("Failed to load row with key '{}': {}", key, e.getMessage());
            }
        }

        // Set the collection field
        try {
            Field collectionField = PojoReflectorCore.findField(pojo.getClass(), collectionFieldName);
            collectionField.setAccessible(true);
            collectionField.set(pojo, rows);
            log.trace("Loaded {} rows into collection '{}'", rows.size(), collectionFieldName);
        } catch (Exception e) {
            throw new Settings2Exception("Failed to set collection field '" + collectionFieldName + "'", e);
        }
    }

    /**
     * Load nested DS_Settings fields recursively.
     */
    private static void loadNestedSettings(DS_Settings pojo) {
        for (Field field : PojoReflectorCore.getNestedSettingsFields(pojo.getClass())) {
            try {
                field.setAccessible(true);
                DS_Settings nestedInstance = (DS_Settings) field.get(pojo);
                if (nestedInstance != null) {
                    load(nestedInstance);
                    log.trace("Loaded nested settings: {}", field.getName());
                }
            } catch (IllegalAccessException e) {
                throw new Settings2Exception("Failed to access nested field: " + field.getName(), e);
            }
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
    public static synchronized void save(DS_Settings pojo) {
        if (baseDir == null) {
            throw new Settings2Exception("AppSettingsJson not initialized. Call init() first.");
        }

        try {
            Path file = getFilePath(pojo.getClass());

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

            // Save nested DS_Settings recursively
            saveNestedSettings(pojo);

            log.trace("Saved {} to {}", pojo.getClass().getSimpleName(), file.getFileName());

        } catch (IOException e) {
            throw new Settings2Exception("Failed to save " + pojo.getClass().getSimpleName(), e);
        }
    }

    /**
     * Convert a POJO to a JSON ObjectNode.
     */
    private static ObjectNode pojoToNode(Object pojo) {
        ObjectNode node = mapper.createObjectNode();
        Class<?> clazz = pojo.getClass();
        DS_Settings settings = (pojo instanceof DS_Settings) ? (DS_Settings) pojo : null;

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

        // Add nested POJOs (non-DS_Settings)
        for (Field nestedField : PojoReflectorCore.getNestedPojoFields(clazz)) {
            try {
                nestedField.setAccessible(true);
                Object nestedPojo = nestedField.get(pojo);
                if (nestedPojo != null) {
                    node.set(nestedField.getName(), pojoToNode(nestedPojo));
                } else {
                    node.putNull(nestedField.getName());
                }
            } catch (IllegalAccessException e) {
                log.warn("Failed to get nested field '{}': {}", nestedField.getName(), e.getMessage());
            }
        }

        return node;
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
     * Save a collection to JSON (DS_MultiRowCollection).
     */
    @SuppressWarnings("unchecked")
    private static void saveCollection(DS_Settings pojo, Path file) throws IOException {
        DS_MultiRowCollection collection = (DS_MultiRowCollection) pojo;
        String collectionFieldName = collection.getCollectionField();
        String[] keyFields = collection.getKeyFields();

        // Get the rows
        List<Object> rows;
        try {
            Field collectionField = PojoReflectorCore.findField(pojo.getClass(), collectionFieldName);
            collectionField.setAccessible(true);
            rows = (List<Object>) collectionField.get(pojo);
        } catch (Exception e) {
            throw new Settings2Exception("Failed to get collection field '" + collectionFieldName + "'", e);
        }

        if (rows == null) {
            rows = List.of();
        }

        // Build keyed JSON object
        ObjectNode root = mapper.createObjectNode();

        for (Object row : rows) {
            String key = buildKeyFromRow(row, keyFields);
            root.set(key, pojoToNode(row));
        }

        writeJson(file, root);
        log.trace("Saved {} rows to collection", rows.size());
    }

    /**
     * Save nested DS_Settings fields recursively.
     */
    private static void saveNestedSettings(DS_Settings pojo) {
        for (Field field : PojoReflectorCore.getNestedSettingsFields(pojo.getClass())) {
            try {
                field.setAccessible(true);
                DS_Settings nestedInstance = (DS_Settings) field.get(pojo);
                if (nestedInstance != null) {
                    save(nestedInstance);
                    log.trace("Saved nested settings: {}", field.getName());
                }
            } catch (IllegalAccessException e) {
                throw new Settings2Exception("Failed to access nested field: " + field.getName(), e);
            }
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    /**
     * Get the file path for a settings class.
     */
    private static Path getFilePath(Class<?> clazz) {
        String fileName = PojoReflectorCore.getStorageKey(clazz) + ".json";
        return baseDir.resolve(fileName);
    }

    /**
     * Build a key string from a POJO's key fields.
     */
    private static String buildKey(DS_Settings pojo) {
        String[] keyFields = PojoReflectorCore.getKeyFields(pojo);
        if (keyFields == null || keyFields.length == 0) {
            return "default";
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < keyFields.length; i++) {
            if (i > 0) sb.append("_");

            Field field = PojoReflectorCore.getField(pojo.getClass(), keyFields[i]);
            if (field != null) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(pojo);
                    sb.append(value != null ? value.toString() : "null");
                } catch (IllegalAccessException e) {
                    sb.append("error");
                }
            }
        }
        return sb.toString();
    }

    /**
     * Build a key string from a row object's key fields.
     */
    private static String buildKeyFromRow(Object row, String[] keyFields) {
        if (keyFields == null || keyFields.length == 0) {
            return String.valueOf(row.hashCode());
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < keyFields.length; i++) {
            if (i > 0) sb.append("_");

            Field field = PojoReflectorCore.getField(row.getClass(), keyFields[i]);
            if (field != null) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(row);
                    sb.append(value != null ? value.toString() : "null");
                } catch (IllegalAccessException e) {
                    sb.append("error");
                }
            }
        }
        return sb.toString();
    }

    /**
     * Convert a key string back to the appropriate type.
     */
    private static Object convertKeyValue(String key, Class<?> type) {
        if (type == String.class) {
            return key;
        }
        if (type == int.class || type == Integer.class) {
            return Integer.parseInt(key);
        }
        if (type == long.class || type == Long.class) {
            return Long.parseLong(key);
        }
        return key;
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
     * Write JSON to file with pretty-printing.
     */
    private static void writeJson(Path file, ObjectNode node) throws IOException {
        mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), node);
    }
}
