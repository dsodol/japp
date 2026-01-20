package com.sodol.dscw.settings2;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Synchronizes database schema with POJO structure.
 * Adds missing columns, removes extra columns.
 */
public class SchemaSync {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Sync table schema to match POJO fields.
     * Adds missing columns, drops extra columns.
     *
     * @param conn Database connection
     * @param tableName Table to sync
     * @param fields POJO fields (from PojoReflector)
     * @param tableCache Table cache to update
     * @param isSingleRow True if DS_SingleRowSettings
     * @param keyFields Key field names for multi-row (null for SingleRow)
     */
    public static void syncSchema(
            Connection conn,
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            TableCache tableCache,
            boolean isSingleRow,
            String[] keyFields
    ) throws SQLException {

        Map<String, TableCache.ColumnInfo> existingColumns = tableCache.getColumns(tableName);
        if (existingColumns == null) {
            log.warn("syncSchema called on non-existent table: {}", tableName);
            return;
        }

        Set<String> pojoFieldNames = new HashSet<>();
        for (PojoReflector.FieldInfo field : fields) {
            pojoFieldNames.add(field.columnName);
        }

        // Determine which columns to skip (primary key columns)
        Set<String> skipColumns = new HashSet<>();
        if (isSingleRow) {
            skipColumns.add("id");
        } else if (keyFields != null) {
            for (String keyField : keyFields) {
                skipColumns.add(keyField);
            }
        }

        // Find columns to add (in POJO but not in table)
        List<PojoReflector.FieldInfo> toAdd = new ArrayList<>();
        for (PojoReflector.FieldInfo field : fields) {
            if (!existingColumns.containsKey(field.columnName)) {
                toAdd.add(field);
            }
        }

        // Find columns to drop (in table but not in POJO, excluding system columns)
        List<String> toDrop = new ArrayList<>();
        for (String colName : existingColumns.keySet()) {
            if (!pojoFieldNames.contains(colName) && !skipColumns.contains(colName)) {
                toDrop.add(colName);
            }
        }

        // Execute alterations
        boolean changed = false;

        for (PojoReflector.FieldInfo field : toAdd) {
            addColumn(conn, tableName, field);
            changed = true;
        }

        for (String colName : toDrop) {
            dropColumn(conn, tableName, colName);
            changed = true;
        }

        // Refresh cache if schema changed
        if (changed) {
            tableCache.refreshTable(conn, tableName);
        }
    }

    /**
     * Add a column to an existing table.
     */
    private static void addColumn(Connection conn, String tableName, PojoReflector.FieldInfo field) throws SQLException {
        // For NOT NULL columns, we need a default value
        String sqlType = field.sqliteType;
        String defaultClause = "";

        if (!field.nullable) {
            // Add default based on type
            if (sqlType.startsWith("INTEGER")) {
                defaultClause = " DEFAULT 0";
            } else if (sqlType.startsWith("REAL")) {
                defaultClause = " DEFAULT 0.0";
            } else if (sqlType.startsWith("TEXT")) {
                defaultClause = " DEFAULT ''";
            }
        }

        String sql = "ALTER TABLE " + tableName + " ADD COLUMN " + field.columnName + " " + sqlType + defaultClause;
        log.info("Adding column: {}", sql);

        try (Statement stmt = conn.createStatement()) {
            stmt.execute(sql);
        }
    }

    /**
     * Drop a column from an existing table.
     * Requires SQLite 3.35.0+.
     */
    private static void dropColumn(Connection conn, String tableName, String columnName) throws SQLException {
        String sql = "ALTER TABLE " + tableName + " DROP COLUMN " + columnName;
        log.info("Dropping column: {}", sql);

        try (Statement stmt = conn.createStatement()) {
            stmt.execute(sql);
        }
    }

    /**
     * Generate CREATE TABLE SQL for a POJO.
     *
     * @param tableName Table name
     * @param fields POJO fields
     * @param isSingleRow True for DS_SingleRowSettings
     * @param keyFields Key field names for composite primary key (null for SingleRow)
     */
    public static String generateCreateTableSql(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            boolean isSingleRow,
            String[] keyFields
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("CREATE TABLE IF NOT EXISTS ").append(tableName).append(" (");

        if (isSingleRow) {
            // Single-row: id with CHECK constraint
            sb.append("id INTEGER PRIMARY KEY CHECK (id = 1)");

            // Add all fields
            for (PojoReflector.FieldInfo field : fields) {
                sb.append(", ").append(field.columnName).append(" ").append(field.sqliteType);
            }
        } else {
            // Multi-row: composite primary key
            Set<String> keyFieldSet = new HashSet<>();
            if (keyFields != null) {
                for (String kf : keyFields) {
                    keyFieldSet.add(kf);
                }
            }

            // Add all fields
            boolean first = true;
            for (PojoReflector.FieldInfo field : fields) {
                if (!first) {
                    sb.append(", ");
                }
                sb.append(field.columnName).append(" ").append(field.sqliteType);
                first = false;
            }

            // Add composite primary key constraint
            if (keyFields != null && keyFields.length > 0) {
                sb.append(", PRIMARY KEY (");
                for (int i = 0; i < keyFields.length; i++) {
                    if (i > 0) {
                        sb.append(", ");
                    }
                    sb.append(keyFields[i]);
                }
                sb.append(")");
            }
        }

        sb.append(")");
        return sb.toString();
    }

    /**
     * Generate INSERT SQL for single-row settings with default values.
     */
    public static String generateInsertSql(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            boolean isSingleRow
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("INSERT INTO ").append(tableName).append(" (");

        if (isSingleRow) {
            sb.append("id");
        }

        for (int i = 0; i < fields.size(); i++) {
            if (isSingleRow || i > 0) {
                sb.append(", ");
            }
            sb.append(fields.get(i).columnName);
        }

        sb.append(") VALUES (");

        if (isSingleRow) {
            sb.append("1");
        }

        for (int i = 0; i < fields.size(); i++) {
            if (isSingleRow || i > 0) {
                sb.append(", ");
            }
            sb.append("?");
        }

        sb.append(")");
        return sb.toString();
    }

    /**
     * Generate UPDATE SQL for single-row settings.
     */
    public static String generateUpdateSql(String tableName, List<PojoReflector.FieldInfo> fields) {
        if (fields.isEmpty()) {
            // Nothing to update, but return valid SQL that does nothing
            return "UPDATE " + tableName + " SET id = 1 WHERE id = 1";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("UPDATE ").append(tableName).append(" SET ");

        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(fields.get(i).columnName).append(" = ?");
        }

        sb.append(" WHERE id = 1");
        return sb.toString();
    }

    /**
     * Generate SELECT SQL for single-row settings.
     */
    public static String generateSelectSql(String tableName, List<PojoReflector.FieldInfo> fields) {
        if (fields.isEmpty()) {
            return "SELECT 1 FROM " + tableName + " WHERE id = 1";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("SELECT ");

        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(fields.get(i).columnName);
        }

        sb.append(" FROM ").append(tableName).append(" WHERE id = 1");
        return sb.toString();
    }

    /**
     * Generate SELECT SQL for multi-row settings (by composite key).
     *
     * @param tableName Table name
     * @param fields POJO fields
     * @param keyFields Key field names for WHERE clause
     * @return SQL with ? placeholders for each key field
     */
    public static String generateSelectByKeysSql(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            String[] keyFields
    ) {
        if (fields.isEmpty()) {
            // Return query that just checks row exists
            StringBuilder sb = new StringBuilder("SELECT 1 FROM ").append(tableName).append(" WHERE ");
            for (int i = 0; i < keyFields.length; i++) {
                if (i > 0) sb.append(" AND ");
                sb.append(keyFields[i]).append(" = ?");
            }
            return sb.toString();
        }

        StringBuilder sb = new StringBuilder();
        sb.append("SELECT ");

        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(fields.get(i).columnName);
        }

        sb.append(" FROM ").append(tableName).append(" WHERE ");
        for (int i = 0; i < keyFields.length; i++) {
            if (i > 0) {
                sb.append(" AND ");
            }
            sb.append(keyFields[i]).append(" = ?");
        }
        return sb.toString();
    }

    /**
     * Generate UPDATE SQL for multi-row settings (by composite key).
     *
     * @param tableName Table name
     * @param fields POJO fields
     * @param keyFields Key field names (excluded from SET, included in WHERE)
     * @return SQL with ? placeholders: first for non-key fields, then for key fields
     */
    public static String generateUpdateByKeysSql(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            String[] keyFields
    ) {
        Set<String> keyFieldSet = new HashSet<>();
        for (String kf : keyFields) {
            keyFieldSet.add(kf);
        }

        StringBuilder sb = new StringBuilder();
        sb.append("UPDATE ").append(tableName).append(" SET ");

        boolean first = true;
        for (PojoReflector.FieldInfo field : fields) {
            if (keyFieldSet.contains(field.columnName)) {
                continue; // Don't update key fields
            }
            if (!first) {
                sb.append(", ");
            }
            sb.append(field.columnName).append(" = ?");
            first = false;
        }

        sb.append(" WHERE ");
        for (int i = 0; i < keyFields.length; i++) {
            if (i > 0) {
                sb.append(" AND ");
            }
            sb.append(keyFields[i]).append(" = ?");
        }
        return sb.toString();
    }

    /**
     * Generate INSERT OR REPLACE (upsert) SQL for multi-row settings.
     */
    public static String generateUpsertSql(
            String tableName,
            List<PojoReflector.FieldInfo> fields
    ) {
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("Cannot upsert with no fields");
        }

        StringBuilder sb = new StringBuilder();
        sb.append("INSERT OR REPLACE INTO ").append(tableName).append(" (");

        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(fields.get(i).columnName);
        }

        sb.append(") VALUES (");

        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append("?");
        }

        sb.append(")");
        return sb.toString();
    }

    // =========================================================================
    // DS_MultiRowCollection methods
    // =========================================================================

    /**
     * Generate SELECT ALL SQL for DS_MultiRowCollection.
     * Returns all rows ordered by key fields.
     *
     * @param tableName Table name
     * @param fields POJO fields
     * @param keyFields Key fields for ORDER BY clause
     */
    public static String generateSelectAllSql(
            String tableName,
            List<PojoReflector.FieldInfo> fields,
            String[] keyFields
    ) {
        if (fields.isEmpty()) {
            return "SELECT 1 FROM " + tableName;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("SELECT ");

        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(fields.get(i).columnName);
        }

        sb.append(" FROM ").append(tableName);

        if (keyFields != null && keyFields.length > 0) {
            sb.append(" ORDER BY ");
            for (int i = 0; i < keyFields.length; i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(keyFields[i]);
            }
        }

        return sb.toString();
    }

    /**
     * Generate DELETE ALL SQL for DS_MultiRowCollection.
     * Clears all rows from the table.
     *
     * @param tableName Table name
     */
    public static String generateDeleteAllSql(String tableName) {
        return "DELETE FROM " + tableName;
    }

    /**
     * Generate INSERT SQL for DS_MultiRowCollection (single row, no id).
     *
     * @param tableName Table name
     * @param fields POJO fields
     */
    public static String generateInsertRowSql(
            String tableName,
            List<PojoReflector.FieldInfo> fields
    ) {
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("Cannot insert row with no fields");
        }

        StringBuilder sb = new StringBuilder();
        sb.append("INSERT INTO ").append(tableName).append(" (");

        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(fields.get(i).columnName);
        }

        sb.append(") VALUES (");

        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append("?");
        }

        sb.append(")");
        return sb.toString();
    }
}
