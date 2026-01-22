package com.sodol.japp.versioner.tests;

import com.sodol.infra.AppLogger;
import com.sodol.japp.subapps.versioner_sync_server.VersionerSyncServer;
import com.sodol.japp.versioner.client.RetryPolicy;
import com.sodol.japp.versioner.client.VersionerClient;
import com.sodol.japp.versioner.shared.ChangeType;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Test long-poll change notifications between two clients.
 */
public class VersionerTest_02 {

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
    private static VersionerClient clientA;
    private static VersionerClient clientB;

    public static void main(String[] args) {
        AppLogger.initializeWithConsole(WORKING_DIR, VersionerTest_02.class, Level.DEBUG);

        try {
            log.info("=== Versioner Test 02: Long-Poll Notifications ===");

            // Setup
            dropAndCreateDatabase();
            startServer();

            // Test
            testLongPollNotification();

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

        try (Connection conn = DriverManager.getConnection(adminUrl, DB_USER, DB_PASS)) {
            try (Statement stmt = conn.createStatement()) {
                log.info("Dropping database '{}' if exists", DB_NAME);
                stmt.execute("DROP DATABASE IF EXISTS " + DB_NAME);
                log.info("Creating database '{}'", DB_NAME);
                stmt.execute("CREATE DATABASE " + DB_NAME);
            }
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
        log.info("Server started");
    }

    private static void testLongPollNotification() throws Exception {
        log.info("--- Test: Long-Poll Notification ---");

        // Latch to wait for notification
        CountDownLatch changeReceived = new CountDownLatch(1);
        Set<ChangeType> receivedTypes = ConcurrentHashMap.newKeySet();

        // Client A: will create a root
        clientA = new VersionerClient(SERVER_URL, RetryPolicy.noRetry());
        clientA.connect();
        waitForConnection(clientA, "A");

        // Client B: will receive notification
        clientB = new VersionerClient(SERVER_URL, RetryPolicy.noRetry());
        clientB.subscribe(ChangeType.ROOTS);
        clientB.setChangeListener(types -> {
            log.info("Client B received change notification: {}", types);
            receivedTypes.addAll(types);
            changeReceived.countDown();
        });
        clientB.connect();
        waitForConnection(clientB, "B");

        // Give polling thread time to start
        Thread.sleep(500);

        // Client A creates a root
        log.info("Client A creating root...");
        FileRoot created = clientA.createRoot(new FileRoot("test_root", "Test description", "*.tmp"));
        log.info("Client A created root: id={}", created.getId());

        // Wait for Client B to receive notification
        log.info("Waiting for Client B notification...");
        boolean received = changeReceived.await(5, TimeUnit.SECONDS);

        if (!received) {
            throw new AssertionError("Client B did not receive change notification within 5 seconds");
        }

        if (!receivedTypes.contains(ChangeType.ROOTS)) {
            throw new AssertionError("Expected ChangeType.ROOTS, got: " + receivedTypes);
        }

        // Client B fetches updated list
        log.info("Client B fetching roots...");
        List<FileRoot> roots = clientB.getRoots();
        log.info("Client B found {} roots", roots.size());

        if (roots.size() != 1) {
            throw new AssertionError("Expected 1 root, got " + roots.size());
        }

        log.info("--- Test passed ---");
    }

    private static void waitForConnection(VersionerClient client, String name) throws InterruptedException {
        int maxWait = 50;
        while (!client.isConnected() && maxWait > 0) {
            Thread.sleep(100);
            maxWait--;
        }
        if (!client.isConnected()) {
            throw new RuntimeException("Client " + name + " failed to connect");
        }
        log.info("Client {} connected", name);
    }

    private static void cleanup() {
        log.info("Cleaning up...");

        if (clientA != null) {
            clientA.shutdown();
            log.info("Client A shutdown");
        }

        if (clientB != null) {
            clientB.shutdown();
            log.info("Client B shutdown");
        }

        if (server != null) {
            server.disconnect();
            log.info("Server disconnected");
        }
    }
}
