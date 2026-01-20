package com.sodol.dscw.settings2;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * In-memory cache of table names and their column metadata.
 * Loaded once at init, updated when tables are created or altered.
 */
public class TableCache {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /**
     * Column info from PRAGMA table_info.
     */
    public static class ColumnInfo {
        public final String name;
        public final String type;
        public final boolean notNull;
        public final boolean isPrimaryKey;

        public ColumnInfo(String name, String type, boolean notNull, boolean isPrimaryKey) {
            this.name = name;
            this.type = type;
            this.notNull = notNull;
            this.isPrimaryKey = isPrimaryKey;
        }

        @Override
        public String toString() {
            return name + " " + type + (notNull ? " NOT NULL" : "") + (isPrimaryKey ? " PK" : "");
        }
    }

    // tableName -> (columnName -> ColumnInfo)
    private final Map<String, Map<String, ColumnInfo>> tables = new HashMap<>();

    /**
     * Load all table metadata from database.
     * Called once at init.
     */
    public void loadFromDatabase(Connection conn) throws SQLException {
        tables.clear();

        // Get all table names
        Set<String> tableNames = new HashSet<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT name FROM sqlite_master WHERE type='table'")) {
            while (rs.next()) {
                tableNames.add(rs.getString("name"));
            }
        }

        log.trace("Found {} tables in database", tableNames.size());

        // Get columns for each table
        for (String tableName : tableNames) {
            Map<String, ColumnInfo> columns = loadTableColumns(conn, tableName);
            tables.put(tableName, columns);
        }
    }

    /**
     * Load column metadata for a single table.
     */
    private Map<String, ColumnInfo> loadTableColumns(Connection conn, String tableName) throws SQLException {
        Map<String, ColumnInfo> columns = new HashMap<>();

        // PRAGMA table_info returns: cid, name, type, notnull, dflt_value, pk
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA table_info(" + tableName + ")")) {
            while (rs.next()) {
                String name = rs.getString("name");
                String type = rs.getString("type");
                boolean notNull = rs.getInt("notnull") == 1;
                boolean isPk = rs.getInt("pk") > 0;

                columns.put(name, new ColumnInfo(name, type, notNull, isPk));
            }
        }

        log.trace("Table {} has {} columns", tableName, columns.size());
        return columns;
    }

    /**
     * Check if a table exists.
     */
    public boolean tableExists(String tableName) {
        return tables.containsKey(tableName);
    }

    /**
     * Get columns for a table.
     * Returns null if table doesn't exist.
     */
    public Map<String, ColumnInfo> getColumns(String tableName) {
        return tables.get(tableName);
    }

    /**
     * Get set of column names for a table.
     */
    public Set<String> getColumnNames(String tableName) {
        Map<String, ColumnInfo> cols = tables.get(tableName);
        if (cols == null) {
            return Set.of();
        }
        return cols.keySet();
    }

    /**
     * Register a newly created table.
     * Called after CREATE TABLE.
     */
    public void registerTable(Connection conn, String tableName) throws SQLException {
        Map<String, ColumnInfo> columns = loadTableColumns(conn, tableName);
        tables.put(tableName, columns);
        log.trace("Registered new table: {} with {} columns", tableName, columns.size());
    }

    /**
     * Refresh column metadata for a table.
     * Called after ALTER TABLE.
     */
    public void refreshTable(Connection conn, String tableName) throws SQLException {
        Map<String, ColumnInfo> columns = loadTableColumns(conn, tableName);
        tables.put(tableName, columns);
        log.trace("Refreshed table: {} now has {} columns", tableName, columns.size());
    }

    /**
     * Get count of cached tables.
     */
    public int getTableCount() {
        return tables.size();
    }
}
