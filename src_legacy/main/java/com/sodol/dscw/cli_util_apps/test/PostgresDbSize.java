package com.sodol.dscw.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.sql.*;

/**
 * Reports PostgreSQL database and table sizes.
 */
public class PostgresDbSize {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");

    private static final String DB_HOST = "192.168.1.55";
    private static final int DB_PORT = 5432;
    private static final String DB_NAME = "test_db";
    private static final String DB_USER = "postgres";
    private static final String DB_PASSWORD = "versioner";

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, PostgresDbSize.class, Level.INFO);

        log.info("PostgreSQL Database Size Report");
        log.info("Host: {}:{}", DB_HOST, DB_PORT);
        log.info("Database: {}", DB_NAME);

        String jdbcUrl = String.format("jdbc:postgresql://%s:%d/%s", DB_HOST, DB_PORT, DB_NAME);

        try (Connection conn = DriverManager.getConnection(jdbcUrl, DB_USER, DB_PASSWORD)) {
            log.info("Connected to PostgreSQL");
            log.info("");

            // Database size
            String dbSize = querySingleString(conn,
                "SELECT pg_size_pretty(pg_database_size(?))");
            log.info("=== DATABASE SIZE ===");
            log.info("  Database '{}': {}", DB_NAME, dbSize);

            // Row count
            long rowCount = querySingleLong(conn, "SELECT COUNT(*) FROM test");
            log.info("");
            log.info("=== TABLE 'test' ===");
            log.info("  Row count: {}", rowCount);

            // Table size (data only, no indexes)
            String tableSize = querySingleString(conn,
                "SELECT pg_size_pretty(pg_table_size('test'))");
            log.info("  Table size (data only): {}", tableSize);

            // Table size with indexes
            String totalSize = querySingleString(conn,
                "SELECT pg_size_pretty(pg_total_relation_size('test'))");
            log.info("  Total size (with indexes): {}", totalSize);

            // TOAST size (compressed large values)
            String toastSize = querySingleString(conn,
                "SELECT pg_size_pretty(pg_table_size(reltoastrelid)) FROM pg_class WHERE relname = 'test'");
            log.info("  TOAST size (compressed text): {}", toastSize);

            // Index size
            String indexSize = querySingleString(conn,
                "SELECT pg_size_pretty(pg_indexes_size('test'))");
            log.info("  Index size: {}", indexSize);

            // Raw bytes for calculations
            log.info("");
            log.info("=== RAW BYTES ===");
            long tableBytes = querySingleLong(conn, "SELECT pg_table_size('test')");
            long totalBytes = querySingleLong(conn, "SELECT pg_total_relation_size('test')");
            long toastBytes = querySingleLong(conn,
                "SELECT pg_table_size(reltoastrelid) FROM pg_class WHERE relname = 'test'");

            log.info("  Table: {} bytes", tableBytes);
            log.info("  Total: {} bytes", totalBytes);
            log.info("  TOAST: {} bytes", toastBytes);

            // Calculate compression ratio
            // Original data size = row_count * avg_content_size
            // Content is ~113KB per row
            if (rowCount > 0) {
                long originalSize = rowCount * 115796; // file size from test
                double compressionRatio = (double) toastBytes / originalSize;
                log.info("");
                log.info("=== COMPRESSION ===");
                log.info("  Original content size: {} bytes ({} MB)", originalSize, originalSize / (1024 * 1024));
                log.info("  TOAST compressed size: {} bytes ({} MB)", toastBytes, toastBytes / (1024 * 1024));
                log.info("  Compression ratio: {}%", String.format("%.1f", compressionRatio * 100));
            }

        } catch (SQLException e) {
            log.error("Database error: {}", e.getMessage(), e);
            throw e;
        }

        log.info("");
        log.info("Done");
    }

    private static String querySingleString(Connection conn, String sql) throws SQLException {
        try (PreparedStatement pstmt = conn.prepareStatement(sql)) {
            if (sql.contains("?")) {
                pstmt.setString(1, DB_NAME);
            }
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getString(1);
                }
                return "N/A";
            }
        }
    }

    private static long querySingleLong(Connection conn, String sql) throws SQLException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            if (rs.next()) {
                return rs.getLong(1);
            }
            return 0;
        }
    }
}
