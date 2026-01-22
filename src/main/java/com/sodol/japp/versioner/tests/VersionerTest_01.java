package com.sodol.japp.versioner.tests;

import com.sodol.infra.AppLogger;
import com.sodol.japp.subapps.versioner_sync_server.VersionerSyncServer;
import com.sodol.japp.versioner.client.RetryPolicy;
import com.sodol.japp.versioner.client.VersionerClient;
import com.sodol.japp.versioner.shared.FileRoot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ch.qos.logback.classic.Level;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

public class VersionerTest_01 {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

    // Database config
    private static final String DB_HOST = "192.168.1.55";
    private static final int DB_PORT = 5432;
    private static final String DB_NAME = "test";
    private static final String DB_USER = "test";
    private static final String DB_PASS = "test";

    // HTTP config
    private static final String SERVER_URL = "http://localhost:8090";

    private static VersionerSyncServer server;
    private static VersionerClient client;

    public static void main(String[] args) {
        AppLogger.initializeWithConsole(WORKING_DIR, VersionerTest_01.class, Level.TRACE);

        try {
            log.info("=== Versioner Test 01 ===");

            // Step 1: Drop and create fresh test database
            dropAndCreateDatabase();

            // Step 2: Start server
            startServer();

            // Step 3: Connect client
            connectClient();

            // Step 4: Test operations
            testCreateAndListRoots();

            log.info("=== All tests passed ===");
        } catch (Exception e) {
            log.error("Test failed: {}", e.getMessage(), e);
        } finally {
            cleanup();
            AppLogger.shutdown();
        }
    }

    private static void dropAndCreateDatabase() throws SQLException {
        String adminUrl = "jdbc:postgresql://" + DB_HOST + ":" + DB_PORT + "/postgres";
        log.info("Connecting to postgres database for admin operations");
        log.trace("URL: {}, user: {}", adminUrl, DB_USER);

        try (Connection conn = DriverManager.getConnection(adminUrl, DB_USER, DB_PASS)) {
            log.info("Connected to postgres database");

            try (Statement stmt = conn.createStatement()) {
                log.info("Dropping database '{}' if exists", DB_NAME);
                stmt.execute("DROP DATABASE IF EXISTS " + DB_NAME);
                log.info("Database dropped");

                log.info("Creating database '{}'", DB_NAME);
                stmt.execute("CREATE DATABASE " + DB_NAME);
                log.info("Database created");
            }
        } catch (SQLException e) {
            log.error("Database operation failed: {}", e.getMessage());
            throw e;
        }

        log.info("Database setup complete");
    }

    private static void startServer() {
        log.info("Starting VersionerSyncServer...");
        server = new VersionerSyncServer();
        server.connect(DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASS);

        if (!server.isConnected()) {
            throw new RuntimeException("Server failed to connect: " + server.getLastError());
        }

        log.info("Server started successfully");
    }

    private static void connectClient() throws Exception {
        log.info("Connecting VersionerClient to {}", SERVER_URL);
        client = new VersionerClient(SERVER_URL, RetryPolicy.noRetry());
        client.connect();

        // Wait for async connection (max 5 seconds)
        int maxWait = 50;
        while (!client.isConnected() && maxWait > 0) {
            Thread.sleep(100);
            maxWait--;
        }

        if (!client.isConnected()) {
            throw new RuntimeException("Client failed to connect to server");
        }

        log.info("Client connected successfully");
    }

    private static void testCreateAndListRoots() throws Exception {
        log.info("--- Test: Create and List Roots ---");

        // Create first root
        FileRoot root1 = new FileRoot("test_root_1", "First test root", "*.tmp");
        log.info("Creating root: {}", root1.getName());
        FileRoot created1 = client.createRoot(root1);
        log.info("Created root with id={}", created1.getId());

        if (created1.getId() <= 0) {
            throw new AssertionError("Expected id > 0, got " + created1.getId());
        }

        // Create second root
        FileRoot root2 = new FileRoot("test_root_2", "Second test root", ".git/");
        log.info("Creating root: {}", root2.getName());
        FileRoot created2 = client.createRoot(root2);
        log.info("Created root with id={}", created2.getId());

        // List all roots
        log.info("Listing all roots...");
        List<FileRoot> roots = client.getRoots();
        log.info("Found {} roots", roots.size());

        for (FileRoot r : roots) {
            log.info("  - {} (id={}): {}", r.getName(), r.getId(), r.getDescription());
        }

        if (roots.size() != 2) {
            throw new AssertionError("Expected 2 roots, got " + roots.size());
        }

        log.info("--- Test passed ---");
    }

    private static void cleanup() {
        log.info("Cleaning up...");

        if (client != null) {
            client.shutdown();
            log.info("Client shutdown");
        }

        if (server != null) {
            server.disconnect();
            log.info("Server disconnected");
        }
    }
}
