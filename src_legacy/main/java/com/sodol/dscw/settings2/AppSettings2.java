package com.sodol.dscw.settings2;

// LoggingConnection is now in this package (settings2)
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * Lightweight ORM for settings storage using SQLite.
 *
 * <p>POJO classes with protected fields map directly to database tables.
 * Schema auto-evolves with the code — columns are added when fields are added,
 * removed when fields are removed.
 *
 * <h2>Field Visibility</h2>
 * <table border="1">
 *   <tr><th>Visibility</th><th>Behavior</th></tr>
 *   <tr><td>{@code protected}</td><td>Persisted to database column</td></tr>
 *   <tr><td>{@code private}</td><td>Transient — not persisted, useful for caches, computed values</td></tr>
 *   <tr><td>{@code public}</td><td>Not scanned — use for getters/setters only</td></tr>
 * </table>
 *
 * <h2>Settings Interfaces</h2>
 *
 * <p>Every settings POJO must implement exactly one interface. The interface
 * determines how the ORM treats the class.
 *
 * <h3>{@link DS_SingleRowSettings} — One Row Per Table</h3>
 * <p>Simplest mode. Table has one row with {@code id = 1}. Use for app-wide
 * or subapp-wide configuration.
 * <pre>{@code
 * public class AppPreferences implements DS_SingleRowSettings {
 *     protected String theme = "dark";
 *     protected int fontSize = 12;
 *     protected boolean showToolbar = true;
 *
 *     private long lastLoadTime;  // transient — not saved
 * }
 *
 * // Usage
 * AppPreferences prefs = AppSettings2.load(new AppPreferences());
 * prefs.theme = "light";
 * AppSettings2.save(prefs);
 * }</pre>
 *
 * <h3>{@link DS_SingleRecordFromMultiRow} — One Record by Composite Key</h3>
 * <p>Multiple independent settings objects in one table, each identified by
 * a composite key. Use for per-frame or per-instance settings.
 * <pre>{@code
 * public class FrameSettings implements DS_SingleRecordFromMultiRow {
 *     // Key fields (form composite primary key)
 *     protected String frameClass;
 *     protected String frameId;
 *
 *     // Data fields
 *     protected int x = 100;
 *     protected int y = 100;
 *     protected int width = 800;
 *     protected int height = 600;
 *
 *     @Override
 *     public String[] getKeyFields() {
 *         return new String[] {"frameClass", "frameId"};
 *     }
 * }
 *
 * // Usage — set key fields before load
 * FrameSettings fs = new FrameSettings();
 * fs.frameClass = "TerminalFrame";
 * fs.frameId = "main";
 * AppSettings2.load(fs);  // SELECT ... WHERE frameClass=? AND frameId=?
 *
 * fs.width = 1024;
 * AppSettings2.save(fs);  // INSERT OR REPLACE (upsert)
 * }</pre>
 *
 * <h3>{@link DS_MultiRowCollection} — Entire Table as Collection</h3>
 * <p>Load/save an entire collection of records as a unit. The POJO defines
 * the row structure (protected fields) and holds the collection (private List).
 * <pre>{@code
 * public class RecentFiles implements DS_MultiRowCollection {
 *     // Row fields (persisted — each row has these)
 *     protected String path;
 *     protected long timestamp;
 *     protected int accessCount;
 *
 *     // Collection holder (private — not a column, holds all rows)
 *     private List<RecentFiles> rows;
 *
 *     @Override
 *     public String[] getKeyFields() { return new String[] {"path"}; }
 *
 *     @Override
 *     public String getCollectionField() { return "rows"; }
 *
 *     public List<RecentFiles> getRows() { return rows; }
 * }
 *
 * // Usage
 * RecentFiles container = new RecentFiles();
 * AppSettings2.load(container);  // container.rows populated with all rows
 *
 * container.getRows().removeIf(f -> f.timestamp < cutoff);
 * AppSettings2.save(container);  // table cleared and repopulated
 * }</pre>
 *
 * <h2>Nested Classes (Flattening)</h2>
 *
 * <p>Settings POJOs can contain other POJOs as fields. Override
 * {@link DS_Settings#shouldFlatten(String)} to flatten nested objects
 * into the parent table with prefixed column names.
 * <pre>{@code
 * public class EditorSettings implements DS_SingleRowSettings {
 *     protected String fontFamily = "Consolas";
 *     protected int fontSize = 12;
 *     protected WindowBounds bounds = new WindowBounds();
 *
 *     @Override
 *     public boolean shouldFlatten(String fieldName) {
 *         return "bounds".equals(fieldName);  // flatten bounds into parent
 *     }
 * }
 *
 * public class WindowBounds {
 *     protected int x = 0;
 *     protected int y = 0;
 *     protected int width = 800;
 *     protected int height = 600;
 * }
 *
 * // Resulting table columns:
 * // id, fontFamily, fontSize, bounds_x, bounds_y, bounds_width, bounds_height
 * }</pre>
 *
 * <h2>Type Mapping</h2>
 * <table border="1">
 *   <tr><th>Java Type</th><th>SQLite Type</th><th>Notes</th></tr>
 *   <tr><td>{@code String}</td><td>TEXT</td><td>Nullable</td></tr>
 *   <tr><td>{@code int}</td><td>INTEGER NOT NULL</td><td>Primitives cannot be null</td></tr>
 *   <tr><td>{@code Integer}</td><td>INTEGER</td><td>Wrappers are nullable</td></tr>
 *   <tr><td>{@code long}, {@code Long}</td><td>INTEGER</td><td></td></tr>
 *   <tr><td>{@code boolean}, {@code Boolean}</td><td>INTEGER</td><td>Stored as 0/1</td></tr>
 *   <tr><td>{@code double}, {@code Double}</td><td>REAL</td><td></td></tr>
 *   <tr><td>{@code Enum}</td><td>TEXT</td><td>Stored by name, not ordinal</td></tr>
 * </table>
 * <p><b>Not persisted:</b> {@code List}, {@code Set}, {@code Map}, arrays.
 *
 * <h2>Schema Evolution</h2>
 * <ul>
 *   <li><b>Adding fields:</b> Column added via ALTER TABLE, gets NULL or default</li>
 *   <li><b>Removing fields:</b> Column dropped via ALTER TABLE, data lost</li>
 *   <li><b>Type changes:</b> Not automatic — requires manual migration</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>All public methods are {@code synchronized}. Safe to call from any thread
 * (UI thread, MCP server threads, background workers). Operations are serialized
 * which matches SQLite's single-writer behavior.
 *
 * <h2>Lifecycle</h2>
 * <pre>{@code
 * // 1. Initialize once at app startup
 * AppSettings2.init(Path.of("data_runtime/settings.db"));
 *
 * // 2. Load/save throughout app lifetime
 * MySettings s = AppSettings2.load(new MySettings());
 * s.setValue("foo");
 * AppSettings2.save(s);
 *
 * // 3. Close at app shutdown
 * AppSettings2.close();
 * }</pre>
 *
 * @see DS_Settings Base interface with {@code shouldFlatten()} method
 * @see DS_SingleRowSettings Single row mode (id = 1)
 * @see DS_SingleRecordFromMultiRow Single record from multi-row table
 * @see DS_MultiRowCollection Collection mode (load/save entire table)
 */
public class AppSettings2 {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static LoggingConnection connection;
    private static TableCache tableCache;
    private static Path dbPath;
    private static boolean freshStart;

    // Set to true to delete database on next startup (then set back to false)
    private static final boolean DELETE_DB_ON_INIT = false;

    /**
     * Initialize the settings database.
     * Opens/creates the database file, enables WAL mode, loads table metadata.
     *
     * Thread-safe: synchronized to prevent concurrent initialization.
     *
     * @param path Path to the SQLite database file
     */
    public static synchronized void init(Path path) throws SQLException {
        if (connection != null) {
            throw new IllegalStateException("AppSettings2 already initialized. Call close() first.");
        }

        // Delete database if flag is set (for development/debugging)
        if (DELETE_DB_ON_INIT && Files.exists(path)) {
            try {
                Files.delete(path);
                log.warn("DELETE_DB_ON_INIT: Deleted database: {}", path);
            } catch (Exception e) {
                log.error("Failed to delete database: {}", e.getMessage());
            }
        }

        dbPath = path;
        freshStart = !Files.exists(path);
        log.info("Initializing AppSettings2 with database: {} (freshStart={})", path, freshStart);

        // Ensure parent directory exists
        try {
            Path parent = path.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
                log.debug("Created directory: {}", parent);
            }
        } catch (Exception e) {
            throw new SQLException("Failed to create database directory", e);
        }

        // Open database
        Connection rawConn = DriverManager.getConnection("jdbc:sqlite:" + path.toString());
        connection = new LoggingConnection(rawConn);

        // Enable WAL mode for better concurrency
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("PRAGMA journal_mode = WAL");
        }

        // Load table metadata
        tableCache = new TableCache();
        tableCache.loadFromDatabase(connection);

        log.info("AppSettings2 initialized. {} tables in cache.", tableCache.getTableCount());
    }

    /**
     * Load settings from database into POJO.
     * Creates table if it doesn't exist, syncs schema if it does.
     *
     * <p>Thread-safe: synchronized to prevent concurrent database access.
     *
     * <p>Behavior by interface type:
     * <ul>
     *   <li>{@link DS_SingleRowSettings}: Load row where id=1</li>
     *   <li>{@link DS_SingleRecordFromMultiRow}: Load row by composite key (set key fields before calling)</li>
     *   <li>{@link DS_MultiRowCollection}: Load all rows into collection field</li>
     * </ul>
     *
     * @param pojo Settings POJO instance with defaults set in constructor
     * @return The same instance, populated with database values
     * @throws Settings2Exception if not initialized or database operation fails
     */
    public static synchronized <T extends DS_Settings> T load(T pojo) {
        if (connection == null) {
            throw new Settings2Exception("AppSettings2 not initialized. Call init() first.");
        }

        try {
            boolean isSingleRow = PojoReflector.isSingleRow(pojo);
            boolean isSingleRecordFromMultiRow = PojoReflector.isSingleRecordFromMultiRow(pojo);
            boolean isMultiRowCollection = PojoReflector.isMultiRowCollection(pojo);

            // For collections, use row class for table name and fields
            Class<?> clazz;
            DS_Settings rowPojo;
            if (isMultiRowCollection) {
                DS_MultiRowCollection collection = (DS_MultiRowCollection) pojo;
                clazz = collection.getRowClass();
                // Create a temporary row instance to call shouldFlatten() on
                try {
                    rowPojo = (DS_Settings) clazz.getDeclaredConstructor().newInstance();
                } catch (Exception e) {
                    throw new SQLException("Failed to create row instance of " + clazz.getName(), e);
                }
            } else {
                clazz = pojo.getClass();
                rowPojo = pojo;
            }

            String tableName = PojoReflector.getTableName(clazz);
            List<PojoReflector.FieldInfo> fields = PojoReflector.getFields(clazz, rowPojo);
            String[] keyFields = getExpandedKeyFields(isMultiRowCollection ? rowPojo : pojo);

            log.trace("Loading {} from table {} ({} fields, singleRow={}, singleRecord={}, collection={})",
                clazz.getSimpleName(), tableName, fields.size(), isSingleRow, isSingleRecordFromMultiRow, isMultiRowCollection);

            boolean tableJustCreated = false;
            if (!tableCache.tableExists(tableName)) {
                // Create table
                createTable(tableName, fields, isSingleRow, keyFields);
                tableJustCreated = true;

                if (isSingleRow) {
                    // Insert default row for single-row
                    insertRow(tableName, fields, pojo, true);
                }
                // For multi-row types, don't insert anything - rows don't exist yet
            } else {
                // Sync schema (add/remove columns)
                SchemaSync.syncSchema(connection, tableName, fields, tableCache, isSingleRow, keyFields);
            }

            // Load values from database
            // Skip loadCollection for newly-created tables — preserve constructor defaults
            if (isMultiRowCollection && tableJustCreated) {
                log.trace("Skipping loadCollection for {} — table just created, preserving constructor defaults", tableName);
            } else if (isMultiRowCollection) {
                loadCollection(tableName, fields, pojo, keyFields);
            } else if (isSingleRecordFromMultiRow) {
                loadFromDatabaseByKeys(tableName, fields, pojo, keyFields);
            } else {
                loadFromDatabase(tableName, fields, pojo, isSingleRow);
            }

            // Load nested DS_Settings fields recursively
            loadNestedSettings(pojo);

            return pojo;
        } catch (SQLException e) {
            throw new Settings2Exception("Failed to load " + pojo.getClass().getSimpleName(), e);
        }
    }

    /**
     * Save POJO settings to database.
     * Creates table if it doesn't exist, syncs schema if it does.
     *
     * <p>Thread-safe: synchronized to prevent concurrent database access.
     *
     * <p>Behavior by interface type:
     * <ul>
     *   <li>{@link DS_SingleRowSettings}: Update row where id=1</li>
     *   <li>{@link DS_SingleRecordFromMultiRow}: Upsert row by composite key (INSERT OR REPLACE)</li>
     *   <li>{@link DS_MultiRowCollection}: Delete all rows, insert all from collection</li>
     * </ul>
     *
     * @param pojo Settings POJO instance with values to save
     * @throws Settings2Exception if not initialized or database operation fails
     */
    public static synchronized void save(DS_Settings pojo) {
        if (connection == null) {
            throw new Settings2Exception("AppSettings2 not initialized. Call init() first.");
        }

        try {
            boolean isSingleRow = PojoReflector.isSingleRow(pojo);
            boolean isSingleRecordFromMultiRow = PojoReflector.isSingleRecordFromMultiRow(pojo);
            boolean isMultiRowCollection = PojoReflector.isMultiRowCollection(pojo);

            // For collections, use row class for table name and fields
            Class<?> clazz;
            DS_Settings rowPojo;
            if (isMultiRowCollection) {
                DS_MultiRowCollection collection = (DS_MultiRowCollection) pojo;
                clazz = collection.getRowClass();
                // Create a temporary row instance to call shouldFlatten() on
                try {
                    rowPojo = (DS_Settings) clazz.getDeclaredConstructor().newInstance();
                } catch (Exception e) {
                    throw new SQLException("Failed to create row instance of " + clazz.getName(), e);
                }
            } else {
                clazz = pojo.getClass();
                rowPojo = pojo;
            }

            String tableName = PojoReflector.getTableName(clazz);
            List<PojoReflector.FieldInfo> fields = PojoReflector.getFields(clazz, rowPojo);
            String[] keyFields = getExpandedKeyFields(isMultiRowCollection ? rowPojo : pojo);

            log.trace("Saving {} to table {} ({} fields, singleRow={}, singleRecord={}, collection={})",
                clazz.getSimpleName(), tableName, fields.size(), isSingleRow, isSingleRecordFromMultiRow, isMultiRowCollection);

            if (!tableCache.tableExists(tableName)) {
                // Create table
                createTable(tableName, fields, isSingleRow, keyFields);
            } else {
                // Sync schema (add/remove columns)
                SchemaSync.syncSchema(connection, tableName, fields, tableCache, isSingleRow, keyFields);
            }

            // Save values to database
            if (isMultiRowCollection) {
                saveCollection(tableName, fields, pojo);
            } else if (isSingleRecordFromMultiRow) {
                upsertByKey(tableName, fields, pojo);
            } else {
                // Single-row: update or insert
                updateInDatabase(tableName, fields, pojo);
            }

            // Save nested DS_Settings fields recursively
            saveNestedSettings(pojo);
        } catch (SQLException e) {
            throw new Settings2Exception("Failed to save " + pojo.getClass().getSimpleName(), e);
        }
    }

    /**
     * Close the database connection.
     *
     * Thread-safe: synchronized to prevent concurrent access during shutdown.
     */
    public static synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
                log.info("AppSettings2 closed.");
            } catch (SQLException e) {
                log.error("Error closing database", e);
            }
            connection = null;
            tableCache = null;
            dbPath = null;
            freshStart = false;
        }
    }

    /**
     * Get the database path.
     *
     * Thread-safe: synchronized for consistent reads.
     */
    public static synchronized Path getDbPath() {
        return dbPath;
    }

    /**
     * Check if this is a fresh start (database was just created).
     * Settings classes use this to populate default values on first run.
     *
     * Thread-safe: synchronized for consistent reads.
     */
    public static synchronized boolean isFreshStart() {
        return freshStart;
    }

    /**
     * Get the connection (for testing/advanced usage).
     *
     * Thread-safe: synchronized for consistent reads.
     */
    public static synchronized Connection getConnection() {
        return connection;
    }

    /**
     * Get the table cache (for testing/advanced usage).
     *
     * Thread-safe: synchronized for consistent reads.
     */
    public static synchronized TableCache getTableCache() {
        return tableCache;
    }

    // =========================================================================
    // Private helpers
    // =========================================================================

    /**
     * Create table (without inserting any rows).
     */
    private static void createTable(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            boolean isSingleRow,
            String[] keyFields
    ) throws SQLException {
        String createSql = SchemaSync.generateCreateTableSql(tableName, fields, isSingleRow, keyFields);
        log.info("Creating table: {}", createSql);

        try (Statement stmt = connection.createStatement()) {
            stmt.execute(createSql);
        }

        // Register in cache
        tableCache.registerTable(connection, tableName);
    }

    /**
     * Insert a row with POJO values.
     */
    private static void insertRow(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            Object pojo,
            boolean isSingleRow
    ) throws SQLException {
        String insertSql = SchemaSync.generateInsertSql(tableName, fields, isSingleRow);
        log.trace("Inserting row: {}", insertSql);

        try (PreparedStatement ps = connection.prepareStatement(insertSql)) {
            setParameters(ps, fields, pojo);
            ps.executeUpdate();
        }
    }

    /**
     * Load values from database into POJO fields (single-row mode, WHERE id=1).
     */
    private static void loadFromDatabase(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            Object pojo,
            boolean isSingleRow
    ) throws SQLException {
        String selectSql = SchemaSync.generateSelectSql(tableName, fields);
        log.trace("Select: {}", selectSql);

        try (PreparedStatement ps = connection.prepareStatement(selectSql);
             ResultSet rs = ps.executeQuery()) {

            if (rs.next()) {
                for (PojoReflector.FieldInfo field : fields) {
                    Object value = rs.getObject(field.columnName);
                    PojoReflector.setValue(pojo, field, value);
                }
            } else {
                log.warn("No row found in table {}. Using defaults.", tableName);
            }
        }
    }

    /**
     * Load values from database into POJO fields (multi-row mode, WHERE key1=? AND key2=?).
     * If no row exists, the POJO keeps its default values.
     */
    private static void loadFromDatabaseByKeys(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            Object pojo,
            String[] keyFields
    ) throws SQLException {
        // Find key field infos and values
        Object[] keyValues = new Object[keyFields.length];
        for (int i = 0; i < keyFields.length; i++) {
            PojoReflector.FieldInfo keyFieldInfo = null;
            for (PojoReflector.FieldInfo f : fields) {
                if (f.columnName.equals(keyFields[i])) {
                    keyFieldInfo = f;
                    break;
                }
            }
            if (keyFieldInfo == null) {
                throw new SQLException("Key field not found: " + keyFields[i]);
            }

            keyValues[i] = PojoReflector.getValue(pojo, keyFieldInfo);
            if (keyValues[i] == null) {
                throw new SQLException("Key field value is null: " + keyFields[i]);
            }
        }

        String selectSql = SchemaSync.generateSelectByKeysSql(tableName, fields, keyFields);
        log.trace("Select by keys: {} [keys={}]", selectSql, java.util.Arrays.toString(keyValues));

        try (PreparedStatement ps = connection.prepareStatement(selectSql)) {
            for (int i = 0; i < keyValues.length; i++) {
                ps.setObject(i + 1, keyValues[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    for (PojoReflector.FieldInfo field : fields) {
                        Object value = rs.getObject(field.columnName);
                        PojoReflector.setValue(pojo, field, value);
                    }
                    log.trace("Loaded row for keys={}", java.util.Arrays.toString(keyValues));
                } else {
                    log.trace("No row found for keys={}. Using defaults.", java.util.Arrays.toString(keyValues));
                }
            }
        }
    }

    /**
     * Update existing row with POJO values (single-row mode).
     */
    private static void updateInDatabase(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            Object pojo
    ) throws SQLException {
        String updateSql = SchemaSync.generateUpdateSql(tableName, fields);
        log.trace("Update: {}", updateSql);

        try (PreparedStatement ps = connection.prepareStatement(updateSql)) {
            setParameters(ps, fields, pojo);
            int affected = ps.executeUpdate();
            if (affected == 0) {
                log.warn("No rows updated in table {}. Inserting new row.", tableName);
                // This shouldn't happen for single-row, but handle it gracefully
                String insertSql = SchemaSync.generateInsertSql(tableName, fields, true);
                try (PreparedStatement insertPs = connection.prepareStatement(insertSql)) {
                    setParameters(insertPs, fields, pojo);
                    insertPs.executeUpdate();
                }
            }
        }
    }

    /**
     * Upsert row by key (multi-row mode, INSERT OR REPLACE).
     */
    private static void upsertByKey(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            Object pojo
    ) throws SQLException {
        String upsertSql = SchemaSync.generateUpsertSql(tableName, fields);
        log.trace("Upsert: {}", upsertSql);

        try (PreparedStatement ps = connection.prepareStatement(upsertSql)) {
            setParameters(ps, fields, pojo);
            ps.executeUpdate();
        }
    }

    /**
     * Set PreparedStatement parameters from POJO field values.
     */
    private static void setParameters(
            PreparedStatement ps,
            List<PojoReflector.FieldInfo> fields,
            Object pojo
    ) throws SQLException {
        for (int i = 0; i < fields.size(); i++) {
            Object value = PojoReflector.getValue(pojo, fields.get(i));
            ps.setObject(i + 1, value);
        }
    }

    /**
     * Get expanded key fields for a POJO.
     * If key fields refer to flattened objects, expands them to column names.
     * Example: "frameId" -> ["frameId_subappClass", "frameId_frameClass", "frameId_suffix"]
     *
     * @param pojo The settings POJO
     * @return Expanded key fields as array, or null if no key fields
     */
    private static String[] getExpandedKeyFields(DS_Settings pojo) {
        List<String> expanded = PojoReflector.expandKeyFields(pojo);
        if (expanded == null) {
            return null;
        }
        return expanded.toArray(new String[0]);
    }

    // =========================================================================
    // DS_MultiRowCollection helpers
    // =========================================================================

    /**
     * Load all rows from database into POJO's collection field.
     *
     * <p>Composite key handling: If a key field's type extends
     * {@link DS_SettingsCompositeKey}, the ORM automatically constructs it
     * from flattened columns using the key class's Map constructor.
     */
    @SuppressWarnings("unchecked")
    private static void loadCollection(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            Object pojo,
            String[] keyFields
    ) throws SQLException {
        DS_MultiRowCollection collection = (DS_MultiRowCollection) pojo;
        String collectionFieldName = collection.getCollectionField();
        if (collectionFieldName == null) {
            throw new SQLException("Collection field not specified for " + pojo.getClass().getName());
        }

        // Get row class (may be different from collection class)
        Class<?> rowClass = collection.getRowClass();

        // Get raw key field names (before expansion)
        String[] rawKeyFields = collection.getKeyFields();
        String keyFieldName = (rawKeyFields != null && rawKeyFields.length > 0) ? rawKeyFields[0] : null;

        // Check if key is a composite key (extends DS_SettingsCompositeKey)
        Field keyField = keyFieldName != null ? PojoReflector.getField(rowClass, keyFieldName) : null;
        boolean keyIsComposite = keyField != null && PojoReflector.isCompositeKey(keyField.getType());

        // Check if key is a flattened object (has columns with prefix)
        boolean keyIsFlattened = keyFieldName != null &&
            fields.stream().anyMatch(f -> f.columnName.startsWith(keyFieldName + "_"));

        String selectSql = SchemaSync.generateSelectAllSql(tableName, fields, keyFields);
        log.trace("Select all: {}", selectSql);

        java.util.List<Object> rows = new java.util.ArrayList<>();

        try (PreparedStatement ps = connection.prepareStatement(selectSql);
             ResultSet rs = ps.executeQuery()) {

            rowLoop:
            while (rs.next()) {
                // 1. Read all columns into map
                java.util.Map<String, Object> columnValues = new java.util.HashMap<>();
                for (PojoReflector.FieldInfo field : fields) {
                    Object value = rs.getObject(field.columnName);
                    columnValues.put(field.columnName, value);
                }

                // 2. Create row instance
                Object rowInstance;
                try {
                    rowInstance = rowClass.getDeclaredConstructor().newInstance();
                } catch (Exception e) {
                    throw new SQLException("Failed to create row instance of " + rowClass.getName(), e);
                }

                // 3. Handle composite key construction
                Object constructedKey = null;
                if (keyIsComposite && keyIsFlattened) {
                    // Automatically construct composite key from flattened columns
                    try {
                        constructedKey = PojoReflector.constructCompositeKey(
                            keyField.getType(), columnValues, keyFieldName);

                        // Set key on the row
                        keyField.setAccessible(true);
                        keyField.set(rowInstance, constructedKey);
                    } catch (Exception e) {
                        log.warn("Failed to construct composite key, skipping row in {}: {}",
                            tableName, e.getMessage());
                        continue rowLoop;
                    }
                } else if (keyIsFlattened) {
                    // Flattened but not a composite key - this is an error
                    log.warn("Flattened key field '{}' does not extend DS_SettingsCompositeKey, skipping row in {}",
                        keyFieldName, tableName);
                    continue rowLoop;
                }
                // else: simple key field, will be set via setValue() below

                // 4. Set non-key fields (and simple key fields if no composite key)
                for (PojoReflector.FieldInfo field : fields) {
                    // Skip flattened key columns if we constructed a composite key
                    if (constructedKey != null && keyFieldName != null &&
                        field.columnName.startsWith(keyFieldName + "_")) {
                        continue;
                    }

                    Object dbValue = columnValues.get(field.columnName);
                    PojoReflector.setValue(rowInstance, field, dbValue);
                }

                rows.add(rowInstance);
            }
        }

        // Set collection field via reflection
        try {
            java.lang.reflect.Field collectionField = findField(pojo.getClass(), collectionFieldName);
            collectionField.setAccessible(true);
            collectionField.set(pojo, rows);
            log.trace("Loaded {} rows into collection field '{}'", rows.size(), collectionFieldName);
        } catch (Exception e) {
            throw new SQLException("Failed to set collection field '" + collectionFieldName + "'", e);
        }
    }

    /**
     * Save all rows from POJO's collection field to database.
     * Clears existing rows and inserts all items from collection.
     */
    @SuppressWarnings("unchecked")
    private static void saveCollection(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            Object pojo
    ) throws SQLException {
        String collectionFieldName = PojoReflector.getCollectionField((DS_Settings) pojo);
        if (collectionFieldName == null) {
            throw new SQLException("Collection field not specified for " + pojo.getClass().getName());
        }

        // Get collection field value via reflection
        java.util.List<Object> rows;
        try {
            java.lang.reflect.Field collectionField = findField(pojo.getClass(), collectionFieldName);
            collectionField.setAccessible(true);
            rows = (java.util.List<Object>) collectionField.get(pojo);
        } catch (Exception e) {
            throw new SQLException("Failed to get collection field '" + collectionFieldName + "'", e);
        }

        if (rows == null) {
            rows = java.util.Collections.emptyList();
        }

        // Delete all existing rows
        String deleteSql = SchemaSync.generateDeleteAllSql(tableName);
        log.trace("Delete all: {}", deleteSql);
        try (Statement stmt = connection.createStatement()) {
            stmt.execute(deleteSql);
        }

        // Insert all rows from collection
        if (!rows.isEmpty()) {
            String insertSql = SchemaSync.generateInsertRowSql(tableName, fields);
            log.trace("Insert row: {}", insertSql);

            try (PreparedStatement ps = connection.prepareStatement(insertSql)) {
                for (Object row : rows) {
                    setParameters(ps, fields, row);
                    ps.executeUpdate();
                }
            }
        }

        log.trace("Saved {} rows from collection field '{}'", rows.size(), collectionFieldName);
    }

    /**
     * Find a field in a class or its superclasses.
     */
    private static java.lang.reflect.Field findField(Class<?> clazz, String fieldName) throws NoSuchFieldException {
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                // Continue to superclass
            }
        }
        throw new NoSuchFieldException("Field '" + fieldName + "' not found in " + clazz.getName());
    }

    // =========================================================================
    // Nested DS_Settings support
    // =========================================================================

    /**
     * Load nested DS_Settings fields recursively.
     * The parent constructor creates the nested instances; we just populate them.
     */
    private static void loadNestedSettings(DS_Settings pojo) {
        List<Field> nestedFields = PojoReflector.getNestedSettingsFields(pojo.getClass());
        for (Field field : nestedFields) {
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

    /**
     * Save nested DS_Settings fields recursively.
     */
    private static void saveNestedSettings(DS_Settings pojo) {
        List<Field> nestedFields = PojoReflector.getNestedSettingsFields(pojo.getClass());
        for (Field field : nestedFields) {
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
}
