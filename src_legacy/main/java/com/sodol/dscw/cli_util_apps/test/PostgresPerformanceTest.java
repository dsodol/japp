package com.sodol.dscw.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * PostgreSQL connection proof-of-concept.
 * Tests insert/read performance with a real document file.
 */
public class PostgresPerformanceTest {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");

    // PostgreSQL connection config
    private static final String DB_HOST = "192.168.1.55";
    private static final int DB_PORT = 5432;
    private static final String DB_NAME = "test_db";
    private static final String DB_USER = "postgres";
    private static final String DB_PASSWORD = "versioner";

    // Test file
    private static final Path TEST_FILE = Path.of("C:\\Users\\dsodo\\project\\2026\\docs_gitted\\Orion_Book_I_Draft_v011.md");

    // Number of iterations
    private static final int ITERATIONS = 2000;

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, PostgresPerformanceTest.class, Level.INFO);

        log.info("PostgreSQL Performance Test starting");
        log.info("Host: {}:{}", DB_HOST, DB_PORT);
        log.info("Database: {}", DB_NAME);
        log.info("Test file: {}", TEST_FILE);
        log.info("Iterations: {}", ITERATIONS);

        // Read test file content
        log.info("Reading test file...");
        String fileContent = Files.readString(TEST_FILE);
        long fileSize = Files.size(TEST_FILE);
        log.info("File size: {} bytes ({} KB)", fileSize, fileSize / 1024);

        // Ensure database exists (connect to 'postgres' first)
        ensureDatabaseExists();

        // Build JDBC URL
        String jdbcUrl = String.format("jdbc:postgresql://%s:%d/%s", DB_HOST, DB_PORT, DB_NAME);
        log.info("JDBC URL: {}", jdbcUrl);

        // Connect and create table
        try (Connection conn = DriverManager.getConnection(jdbcUrl, DB_USER, DB_PASSWORD)) {
            log.info("Connected to PostgreSQL");

            // Create table if not exists
            createTable(conn);

            // Run performance test
            runPerformanceTest(conn, TEST_FILE.toString(), fileContent, fileSize);

        } catch (SQLException e) {
            log.error("Database error: {}", e.getMessage(), e);
            throw e;
        }

        log.info("Test completed");
    }

    private static void ensureDatabaseExists() throws SQLException {
        String adminUrl = String.format("jdbc:postgresql://%s:%d/postgres", DB_HOST, DB_PORT);
        log.info("Checking if database '{}' exists...", DB_NAME);

        try (Connection conn = DriverManager.getConnection(adminUrl, DB_USER, DB_PASSWORD)) {
            // Check if database exists
            String checkSql = "SELECT 1 FROM pg_database WHERE datname = ?";
            try (PreparedStatement pstmt = conn.prepareStatement(checkSql)) {
                pstmt.setString(1, DB_NAME);
                try (ResultSet rs = pstmt.executeQuery()) {
                    if (rs.next()) {
                        log.info("Database '{}' already exists", DB_NAME);
                        return;
                    }
                }
            }

            // Create database
            log.info("Creating database '{}'...", DB_NAME);
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE DATABASE " + DB_NAME);
            }
            log.info("Database '{}' created", DB_NAME);
        }
    }

    private static void createTable(Connection conn) throws SQLException {
        log.info("Creating table if not exists...");

        String sql = """
            CREATE TABLE IF NOT EXISTS test (
                id SERIAL PRIMARY KEY,
                file_path TEXT NOT NULL,
                content TEXT NOT NULL,
                file_size BIGINT,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """;

        try (Statement stmt = conn.createStatement()) {
            stmt.execute(sql);
        }

        log.info("Table ready");
    }

    private static void runPerformanceTest(Connection conn, String filePath, String content, long fileSize) throws SQLException {
        log.info("Starting performance test with {} iterations...", ITERATIONS);

        // Timing collections
        List<Long> insertTimes = new ArrayList<>(ITERATIONS);
        List<Long> readTimes = new ArrayList<>(ITERATIONS);

        String insertSql = "INSERT INTO test (file_path, content, file_size) VALUES (?, ?, ?) RETURNING id";
        String selectSql = "SELECT id, file_path, content, file_size, created_at FROM test WHERE id = ?";

        // Ensure autocommit is on (no batching)
        conn.setAutoCommit(true);

        long totalStart = System.nanoTime();

        for (int i = 0; i < ITERATIONS; i++) {
            // INSERT
            long insertStart = System.nanoTime();
            int insertedId;

            try (PreparedStatement pstmt = conn.prepareStatement(insertSql)) {
                pstmt.setString(1, filePath);
                pstmt.setString(2, content);
                pstmt.setLong(3, fileSize);

                try (ResultSet rs = pstmt.executeQuery()) {
                    rs.next();
                    insertedId = rs.getInt(1);
                }
            }

            long insertEnd = System.nanoTime();
            insertTimes.add(insertEnd - insertStart);

            // READ
            long readStart = System.nanoTime();

            try (PreparedStatement pstmt = conn.prepareStatement(selectSql)) {
                pstmt.setInt(1, insertedId);

                try (ResultSet rs = pstmt.executeQuery()) {
                    if (rs.next()) {
                        // Read all columns to simulate real usage
                        int id = rs.getInt("id");
                        String path = rs.getString("file_path");
                        String readContent = rs.getString("content");
                        long size = rs.getLong("file_size");
                        Timestamp ts = rs.getTimestamp("created_at");

                        // Verify content matches
                        if (!content.equals(readContent)) {
                            log.warn("Content mismatch at iteration {}", i);
                        }
                    }
                }
            }

            long readEnd = System.nanoTime();
            readTimes.add(readEnd - readStart);

            // Progress log every 100 iterations
            if ((i + 1) % 100 == 0) {
                log.info("Progress: {}/{} iterations completed", i + 1, ITERATIONS);
            }
        }

        long totalEnd = System.nanoTime();
        long totalTimeMs = (totalEnd - totalStart) / 1_000_000;

        // Calculate statistics
        printStatistics("INSERT", insertTimes);
        printStatistics("READ", readTimes);

        log.info("=== SUMMARY ===");
        log.info("Total iterations: {}", ITERATIONS);
        log.info("Total time: {} ms ({} seconds)", totalTimeMs, totalTimeMs / 1000.0);
        log.info("Average cycle (insert+read): {} ms", totalTimeMs / (double) ITERATIONS);
    }

    private static void printStatistics(String operation, List<Long> timesNanos) {
        long sum = 0;
        long min = Long.MAX_VALUE;
        long max = Long.MIN_VALUE;

        for (long t : timesNanos) {
            sum += t;
            if (t < min) min = t;
            if (t > max) max = t;
        }

        double avgMs = (sum / (double) timesNanos.size()) / 1_000_000.0;
        double minMs = min / 1_000_000.0;
        double maxMs = max / 1_000_000.0;
        double totalMs = sum / 1_000_000.0;

        log.info("=== {} Statistics ===", operation);
        log.info("  Total: {} ms", String.format("%.2f", totalMs));
        log.info("  Average: {} ms", String.format("%.2f", avgMs));
        log.info("  Min: {} ms", String.format("%.2f", minMs));
        log.info("  Max: {} ms", String.format("%.2f", maxMs));
    }
}
