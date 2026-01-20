package com.sodol.dscw.cli_util_apps.test;

import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_SingleRowSettings;
import com.sodol.dscw.settings2.PojoReflector;
import com.sodol.dscw.settings2.TableCache;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test utility for Settings ORM prototype.
 * Run via MCP: runJavaUtilityClassWithoutCompilation
 *
 * Test directory: data_runtime/test_settings_orm/
 */
public class Test_Settings_ORM {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path TEST_DIR = Path.of("data_runtime/test_settings_orm");
    private static final Path TEST_DB = TEST_DIR.resolve("test.db");

    private static int passed = 0;
    private static int failed = 0;
    private static List<String> failures = new ArrayList<>();

    // =========================================================================
    // Test POJOs
    // =========================================================================

    public static class BasicSettings implements DS_SingleRowSettings {
        protected String serverUrl = "http://localhost:8080";
        protected int port = 9000;

        public String getServerUrl() { return serverUrl; }
        public void setServerUrl(String serverUrl) { this.serverUrl = serverUrl; }
        public int getPort() { return port; }
        public void setPort(int port) { this.port = port; }
    }

    public static class AllTypesSettings implements DS_SingleRowSettings {
        protected String stringVal = "hello";
        protected int intVal = 42;
        protected Integer integerVal = null;
        protected long longVal = 123456789L;
        protected Long longObjVal = null;
        protected boolean boolVal = true;
        protected Boolean booleanVal = null;
        protected double doubleVal = 3.14;
        protected Double doubleObjVal = null;
        protected TestEnum enumVal = TestEnum.FIRST;

        // Getters and setters
        public String getStringVal() { return stringVal; }
        public void setStringVal(String v) { this.stringVal = v; }
        public int getIntVal() { return intVal; }
        public void setIntVal(int v) { this.intVal = v; }
        public Integer getIntegerVal() { return integerVal; }
        public void setIntegerVal(Integer v) { this.integerVal = v; }
        public long getLongVal() { return longVal; }
        public void setLongVal(long v) { this.longVal = v; }
        public Long getLongObjVal() { return longObjVal; }
        public void setLongObjVal(Long v) { this.longObjVal = v; }
        public boolean isBoolVal() { return boolVal; }
        public void setBoolVal(boolean v) { this.boolVal = v; }
        public Boolean getBooleanVal() { return booleanVal; }
        public void setBooleanVal(Boolean v) { this.booleanVal = v; }
        public double getDoubleVal() { return doubleVal; }
        public void setDoubleVal(double v) { this.doubleVal = v; }
        public Double getDoubleObjVal() { return doubleObjVal; }
        public void setDoubleObjVal(Double v) { this.doubleObjVal = v; }
        public TestEnum getEnumVal() { return enumVal; }
        public void setEnumVal(TestEnum v) { this.enumVal = v; }
    }

    public enum TestEnum {
        FIRST, SECOND, THIRD
    }

    public static class SettingsWithNewField implements DS_SingleRowSettings {
        protected String serverUrl = "http://localhost:8080";
        protected String newField = "new default";

        public String getServerUrl() { return serverUrl; }
        public String getNewField() { return newField; }
    }

    public static class SettingsWithoutOldField implements DS_SingleRowSettings {
        protected String serverUrl = "http://localhost:8080";
        // obsoleteField removed

        public String getServerUrl() { return serverUrl; }
    }

    // Removed: UnannotatedSettings - compile-time enforcement via DS_Settings interface

    public static class SettingsA implements DS_SingleRowSettings {
        protected String valueA = "A-default";
        public String getValueA() { return valueA; }
    }

    public static class SettingsB implements DS_SingleRowSettings {
        protected String valueB = "B-default";
        public String getValueB() { return valueB; }
    }

    // =========================================================================
    // Main
    // =========================================================================

    public static void main(String[] args) {
        // Initialize AppLogger with working directory
        Path wd = Path.of(".");
        AppLogger.initialize(wd, Test_Settings_ORM.class);

        log.info("=".repeat(60));
        log.info("Settings ORM Test Suite");
        log.info("Test directory: {}", TEST_DIR.toAbsolutePath());
        log.info("=".repeat(60));

        try {
            // Ensure clean test directory
            cleanTestDir();

            // Run test cases
            tc1_freshStartTableCreation();
            tc2_saveCreatesTable();
            tc3_loadExistingData();
            tc4_saveOverwritesExisting();
            tc5_schemaEvolutionAddColumn();
            tc6_schemaEvolutionRemoveColumn();
            tc7_allSupportedTypes();
            tc8_enumHandling();
            tc9_interfaceTypeChecks();
            tc10_nullWrapperVsPrimitive();
            tc11_multiplePojosSeparateTables();
            tc12_metadataCacheEfficiency();
            tc13_threadSafety();

        } catch (Exception e) {
            log.error("!!! UNEXPECTED ERROR !!!", e);
        }

        // Summary
        log.info("");
        log.info("=".repeat(60));
        log.info("RESULTS: {} passed, {} failed", passed, failed);
        if (!failures.isEmpty()) {
            log.info("Failed tests:");
            for (String f : failures) {
                log.info("  - {}", f);
            }
        }
        log.info("=".repeat(60));
    }

    // =========================================================================
    // Test Cases
    // =========================================================================

    private static void tc1_freshStartTableCreation() throws Exception {
        log.info("TC1: Fresh Start - Table Creation");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            // Load should create table and insert defaults
            BasicSettings settings = AppSettings2.load(new BasicSettings());

            // Verify database file exists
            assertTrue("Database file exists", Files.exists(TEST_DB));

            // Verify table exists in cache
            String tableName = PojoReflector.getTableName(BasicSettings.class);
            assertTrue("Table in cache", AppSettings2.getTableCache().tableExists(tableName));

            // Verify POJO has defaults (unchanged)
            assertEquals("serverUrl default", "http://localhost:8080", settings.getServerUrl());
            assertEquals("port default", 9000, settings.getPort());

            // Verify row exists in database
            try (Statement stmt = AppSettings2.getConnection().createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT * FROM " + tableName + " WHERE id = 1")) {
                assertTrue("Row exists", rs.next());
                assertEquals("serverUrl in DB", "http://localhost:8080", rs.getString("serverUrl"));
                assertEquals("port in DB", 9000, rs.getInt("port"));
            }

            pass("TC1");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc2_saveCreatesTable() throws Exception {
        log.info("TC2: Fresh Start - Save Creates Table");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            // Modify and save without prior load
            BasicSettings settings = new BasicSettings();
            settings.setPort(3000);
            AppSettings2.save(settings);

            // Verify table created with values
            String tableName = PojoReflector.getTableName(BasicSettings.class);
            try (Statement stmt = AppSettings2.getConnection().createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT * FROM " + tableName + " WHERE id = 1")) {
                assertTrue("Row exists", rs.next());
                assertEquals("port saved", 3000, rs.getInt("port"));
            }

            pass("TC2");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc3_loadExistingData() throws Exception {
        log.info("TC3: Load Existing Data");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            // First, create table and save custom values
            BasicSettings initial = new BasicSettings();
            initial.setServerUrl("http://custom:8080");
            initial.setPort(3000);
            AppSettings2.save(initial);

            // Now load into a new instance with different defaults
            BasicSettings loaded = AppSettings2.load(new BasicSettings());

            // Should have database values, not defaults
            assertEquals("serverUrl from DB", "http://custom:8080", loaded.getServerUrl());
            assertEquals("port from DB", 3000, loaded.getPort());

            pass("TC3");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc4_saveOverwritesExisting() throws Exception {
        log.info("TC4: Save Overwrites Existing");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            // Create initial
            BasicSettings settings = AppSettings2.load(new BasicSettings());
            assertEquals("initial port", 9000, settings.getPort());

            // Modify and save
            settings.setPort(5000);
            AppSettings2.save(settings);

            // Verify in database
            String tableName = PojoReflector.getTableName(BasicSettings.class);
            try (Statement stmt = AppSettings2.getConnection().createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT port FROM " + tableName + " WHERE id = 1")) {
                assertTrue("Row exists", rs.next());
                assertEquals("port updated", 5000, rs.getInt("port"));
            }

            pass("TC4");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc5_schemaEvolutionAddColumn() throws Exception {
        log.info("TC5: Schema Evolution - Add Column");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            // Create table with BasicSettings (serverUrl, port)
            BasicSettings basic = AppSettings2.load(new BasicSettings());

            // Now load SettingsWithNewField which has serverUrl + newField
            // But it's a different class, so different table
            // We need to simulate by manually creating a table first

            // Let's do this differently: create the table manually with fewer columns
            String tableName = PojoReflector.getTableName(SettingsWithNewField.class);
            try (Statement stmt = AppSettings2.getConnection().createStatement()) {
                stmt.execute("CREATE TABLE " + tableName + " (id INTEGER PRIMARY KEY CHECK (id = 1), serverUrl TEXT)");
                stmt.execute("INSERT INTO " + tableName + " (id, serverUrl) VALUES (1, 'http://test:1234')");
            }
            AppSettings2.getTableCache().registerTable(AppSettings2.getConnection(), tableName);

            // Now load - should add newField column
            SettingsWithNewField settings = AppSettings2.load(new SettingsWithNewField());

            // Verify newField column was added
            try (Statement stmt = AppSettings2.getConnection().createStatement();
                 ResultSet rs = stmt.executeQuery("PRAGMA table_info(" + tableName + ")")) {
                boolean hasNewField = false;
                while (rs.next()) {
                    if ("newField".equals(rs.getString("name"))) {
                        hasNewField = true;
                        break;
                    }
                }
                assertTrue("newField column added", hasNewField);
            }

            // POJO should have default for new field
            assertEquals("newField has default", "new default", settings.getNewField());
            // And loaded value for existing field
            assertEquals("serverUrl loaded", "http://test:1234", settings.getServerUrl());

            pass("TC5");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc6_schemaEvolutionRemoveColumn() throws Exception {
        log.info("TC6: Schema Evolution - Remove Column");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            // Create table with extra column
            String tableName = PojoReflector.getTableName(SettingsWithoutOldField.class);
            try (Statement stmt = AppSettings2.getConnection().createStatement()) {
                stmt.execute("CREATE TABLE " + tableName +
                    " (id INTEGER PRIMARY KEY CHECK (id = 1), serverUrl TEXT, obsoleteField TEXT)");
                stmt.execute("INSERT INTO " + tableName +
                    " (id, serverUrl, obsoleteField) VALUES (1, 'http://test', 'old value')");
            }
            AppSettings2.getTableCache().registerTable(AppSettings2.getConnection(), tableName);

            // Load POJO without obsoleteField - should drop the column
            SettingsWithoutOldField settings = AppSettings2.load(new SettingsWithoutOldField());

            // Verify obsoleteField column was dropped
            try (Statement stmt = AppSettings2.getConnection().createStatement();
                 ResultSet rs = stmt.executeQuery("PRAGMA table_info(" + tableName + ")")) {
                boolean hasObsolete = false;
                while (rs.next()) {
                    if ("obsoleteField".equals(rs.getString("name"))) {
                        hasObsolete = true;
                        break;
                    }
                }
                assertTrue("obsoleteField column dropped", !hasObsolete);
            }

            assertEquals("serverUrl loaded", "http://test", settings.getServerUrl());

            pass("TC6");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc7_allSupportedTypes() throws Exception {
        log.info("TC7: All Supported Types");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            // Load with defaults
            AllTypesSettings settings = AppSettings2.load(new AllTypesSettings());

            // Verify defaults loaded (fresh table)
            assertEquals("stringVal", "hello", settings.getStringVal());
            assertEquals("intVal", 42, settings.getIntVal());
            assertEquals("integerVal", null, settings.getIntegerVal());
            assertEquals("longVal", 123456789L, settings.getLongVal());
            assertEquals("longObjVal", null, settings.getLongObjVal());
            assertEquals("boolVal", true, settings.isBoolVal());
            assertEquals("booleanVal", null, settings.getBooleanVal());
            assertEquals("doubleVal", 3.14, settings.getDoubleVal());
            assertEquals("doubleObjVal", null, settings.getDoubleObjVal());
            assertEquals("enumVal", TestEnum.FIRST, settings.getEnumVal());

            // Modify all values
            settings.setStringVal("world");
            settings.setIntVal(100);
            settings.setIntegerVal(200);
            settings.setLongVal(999999999L);
            settings.setLongObjVal(888888888L);
            settings.setBoolVal(false);
            settings.setBooleanVal(true);
            settings.setDoubleVal(2.71);
            settings.setDoubleObjVal(1.41);
            settings.setEnumVal(TestEnum.THIRD);

            // Save
            AppSettings2.save(settings);

            // Load into fresh instance
            AllTypesSettings loaded = AppSettings2.load(new AllTypesSettings());

            // Verify round-trip
            assertEquals("stringVal round-trip", "world", loaded.getStringVal());
            assertEquals("intVal round-trip", 100, loaded.getIntVal());
            assertEquals("integerVal round-trip", (Integer) 200, loaded.getIntegerVal());
            assertEquals("longVal round-trip", 999999999L, loaded.getLongVal());
            assertEquals("longObjVal round-trip", (Long) 888888888L, loaded.getLongObjVal());
            assertEquals("boolVal round-trip", false, loaded.isBoolVal());
            assertEquals("booleanVal round-trip", Boolean.TRUE, loaded.getBooleanVal());
            assertEquals("doubleVal round-trip", 2.71, loaded.getDoubleVal());
            assertEquals("doubleObjVal round-trip", 1.41, loaded.getDoubleObjVal());
            assertEquals("enumVal round-trip", TestEnum.THIRD, loaded.getEnumVal());

            pass("TC7");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc8_enumHandling() throws Exception {
        log.info("TC8: Enum Handling (stored as TEXT)");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            AllTypesSettings settings = new AllTypesSettings();
            settings.setEnumVal(TestEnum.SECOND);
            AppSettings2.save(settings);

            // Query raw value
            String tableName = PojoReflector.getTableName(AllTypesSettings.class);
            try (Statement stmt = AppSettings2.getConnection().createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT enumVal FROM " + tableName + " WHERE id = 1")) {
                assertTrue("Row exists", rs.next());
                String rawValue = rs.getString("enumVal");
                assertEquals("Enum stored as TEXT", "SECOND", rawValue);
            }

            pass("TC8");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc9_interfaceTypeChecks() throws Exception {
        log.info("TC9: Interface Type Checks");

        // Verify isSingleRow works with interfaces
        BasicSettings single = new BasicSettings();
        assertTrue("BasicSettings is single-row", PojoReflector.isSingleRow(single));
        assertTrue("BasicSettings is not single-record-from-multi-row", !PojoReflector.isSingleRecordFromMultiRow(single));
        assertTrue("BasicSettings is not multi-row-collection", !PojoReflector.isMultiRowCollection(single));

        // Verify getKeyFields returns null for single-row
        assertEquals("Single-row has no keyFields", null, PojoReflector.getKeyFields(single));

        pass("TC9");
    }

    private static void tc10_nullWrapperVsPrimitive() throws Exception {
        log.info("TC10: Null Wrapper vs Primitive");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            // Create table and insert row with NULL for integerVal
            String tableName = PojoReflector.getTableName(AllTypesSettings.class);
            AllTypesSettings initial = AppSettings2.load(new AllTypesSettings());
            initial.setIntegerVal(null);
            initial.setIntVal(99);
            AppSettings2.save(initial);

            // Load fresh
            AllTypesSettings loaded = AppSettings2.load(new AllTypesSettings());

            // Integer (wrapper) should be null
            assertEquals("integerVal is null", null, loaded.getIntegerVal());
            // int (primitive) should have value
            assertEquals("intVal is 99", 99, loaded.getIntVal());

            pass("TC10");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc11_multiplePojosSeparateTables() throws Exception {
        log.info("TC11: Multiple POJOs - Separate Tables");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            // Load both
            SettingsA a = AppSettings2.load(new SettingsA());
            SettingsB b = AppSettings2.load(new SettingsB());

            // Verify separate tables
            String tableA = PojoReflector.getTableName(SettingsA.class);
            String tableB = PojoReflector.getTableName(SettingsB.class);

            assertTrue("Table A exists", AppSettings2.getTableCache().tableExists(tableA));
            assertTrue("Table B exists", AppSettings2.getTableCache().tableExists(tableB));
            assertTrue("Different tables", !tableA.equals(tableB));

            // Verify data isolation
            assertEquals("A has default", "A-default", a.getValueA());
            assertEquals("B has default", "B-default", b.getValueB());

            pass("TC11");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc12_metadataCacheEfficiency() throws Exception {
        log.info("TC12: Metadata Cache Efficiency");
        cleanTestDir();

        // This is hard to test precisely without SQL counting,
        // but we can verify the cache is populated correctly
        AppSettings2.init(TEST_DB);
        try {
            // Initially empty cache (fresh DB)
            int initialCount = AppSettings2.getTableCache().getTableCount();
            assertEquals("Initial cache empty", 0, initialCount);

            // Load SettingsA - creates table
            AppSettings2.load(new SettingsA());
            int afterA = AppSettings2.getTableCache().getTableCount();
            assertEquals("Cache has 1 table after A", 1, afterA);

            // Load SettingsA again - should use cache, not create
            AppSettings2.load(new SettingsA());
            int afterA2 = AppSettings2.getTableCache().getTableCount();
            assertEquals("Cache still has 1 table", 1, afterA2);

            // Load SettingsB - creates new table
            AppSettings2.load(new SettingsB());
            int afterB = AppSettings2.getTableCache().getTableCount();
            assertEquals("Cache has 2 tables after B", 2, afterB);

            pass("TC12");
        } finally {
            AppSettings2.close();
        }
    }

    private static void tc13_threadSafety() throws Exception {
        log.info("TC13: Thread Safety - Concurrent Access");
        cleanTestDir();

        AppSettings2.init(TEST_DB);
        try {
            // Create initial settings
            BasicSettings initial = AppSettings2.load(new BasicSettings());

            // Concurrency test parameters
            int numThreads = 10;
            int operationsPerThread = 50;
            CountDownLatch startLatch = new CountDownLatch(1);
            CountDownLatch doneLatch = new CountDownLatch(numThreads);
            AtomicInteger errors = new AtomicInteger(0);
            AtomicInteger operations = new AtomicInteger(0);

            // Create threads that do concurrent load/save
            for (int i = 0; i < numThreads; i++) {
                final int threadId = i;
                new Thread(() -> {
                    try {
                        startLatch.await(); // Wait for signal to start
                        for (int j = 0; j < operationsPerThread; j++) {
                            try {
                                if (j % 2 == 0) {
                                    // Even: load
                                    BasicSettings s = AppSettings2.load(new BasicSettings());
                                    operations.incrementAndGet();
                                } else {
                                    // Odd: save
                                    BasicSettings s = new BasicSettings();
                                    s.setPort(threadId * 1000 + j);
                                    AppSettings2.save(s);
                                    operations.incrementAndGet();
                                }
                            } catch (Exception e) {
                                errors.incrementAndGet();
                                log.info("  Thread {} error: {}", threadId, e.getMessage());
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        doneLatch.countDown();
                    }
                }).start();
            }

            // Start all threads simultaneously
            long startTime = System.currentTimeMillis();
            startLatch.countDown();

            // Wait for all to complete
            doneLatch.await();
            long elapsed = System.currentTimeMillis() - startTime;

            // Verify results
            int expectedOps = numThreads * operationsPerThread;
            log.info("  Completed {}/{} operations in {}ms with {} errors",
                operations.get(), expectedOps, elapsed, errors.get());

            assertEquals("All operations completed", expectedOps, operations.get());
            assertEquals("No errors", 0, errors.get());

            // Verify database is still consistent
            BasicSettings finalSettings = AppSettings2.load(new BasicSettings());
            assertTrue("Can still load after concurrent access", finalSettings != null);

            pass("TC13");
        } finally {
            AppSettings2.close();
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private static void cleanTestDir() throws Exception {
        if (Files.exists(TEST_DIR)) {
            Files.walk(TEST_DIR)
                .sorted((a, b) -> b.compareTo(a)) // reverse order for delete
                .forEach(p -> {
                    try { Files.delete(p); } catch (Exception e) { /* ignore */ }
                });
        }
        Files.createDirectories(TEST_DIR);
    }

    private static void assertTrue(String msg, boolean condition) {
        if (!condition) {
            throw new AssertionError("Assertion failed: " + msg);
        }
    }

    private static void assertEquals(String msg, Object expected, Object actual) {
        if (expected == null) {
            if (actual != null) {
                throw new AssertionError(msg + ": expected null but was " + actual);
            }
        } else if (!expected.equals(actual)) {
            throw new AssertionError(msg + ": expected " + expected + " but was " + actual);
        }
    }

    private static void pass(String testName) {
        log.info("  PASS: {}", testName);
        passed++;
    }

    private static void fail(String testName, String reason) {
        log.info("  FAIL: {} - {}", testName, reason);
        failed++;
        failures.add(testName + ": " + reason);
    }
}
