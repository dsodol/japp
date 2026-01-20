package com.sodol.dscw.cli_util_apps;

import com.sodol.dscw.subapps.gitwatch.GitWatchService;
import com.sodol.dscw.subapps.gitwatch.OpRecord;
import com.sodol.dscw.subapps.gitwatch.WatchedRepo;
import com.sodol.git_warp_drive.Warp;
import com.sodol.git_warp_drive.executor.GitExecutorConfig;
import com.sodol.infra.SandboxRegistryAllAllowed;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Integration test for GitWatchService.
 *
 * Tests the REAL service logic without UI.
 * Specifically tests that deletions and renames are properly logged.
 *
 * Usage: java GitWatchIntegrationTest.java <test-repo-path>
 *
 * The test repo should already be git initialized.
 */
public class GitWatchIntegrationTest {

    private static final int POLL_INTERVAL_MS = 1000;   // 1 second
    private static final int DEBOUNCE_MS = 1000;        // 1 second
    private static final int WAIT_TIME_MS = 4000;       // Wait for poll + debounce + buffer

    private final Path repoPath;
    private final Path opsLogFile;
    private GitWatchService service;
    private Warp warp;

    private int testsPassed = 0;
    private int testsFailed = 0;

    public GitWatchIntegrationTest(Path repoPath) {
        this.repoPath = repoPath;
        this.opsLogFile = repoPath.resolve("test_gitwatch_ops.jsonl");
    }

    public static void main(String[] args) {
        if (args.length < 1) {
            System.err.println("Usage: java GitWatchIntegrationTest.java <test-repo-path>");
            System.err.println("  The test repo should already be git initialized.");
            System.exit(1);
        }

        Path repoPath = Path.of(args[0]);
        if (!Files.isDirectory(repoPath)) {
            System.err.println("ERROR: Not a directory: " + repoPath);
            System.exit(1);
        }

        if (!Files.isDirectory(repoPath.resolve(".git"))) {
            System.err.println("ERROR: Not a git repository: " + repoPath);
            System.exit(1);
        }

        GitWatchIntegrationTest test = new GitWatchIntegrationTest(repoPath);
        test.run();
    }

    public void run() {
        header("GITWATCH INTEGRATION TEST");
        System.out.println("Repository: " + repoPath.toAbsolutePath());
        System.out.println("Ops log:    " + opsLogFile);
        System.out.println("Timestamp:  " + LocalDateTime.now());
        System.out.println();

        try {
            setup();

            // Run test scenarios
            testModify();
            testDelete();
            testRename();

            teardown();

        } catch (Exception e) {
            System.err.println("TEST ERROR: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }

        // Summary
        header("TEST RESULTS");
        System.out.println("Passed: " + testsPassed);
        System.out.println("Failed: " + testsFailed);
        System.out.println();

        if (testsFailed > 0) {
            System.out.println("❌ SOME TESTS FAILED");
            System.exit(1);
        } else {
            System.out.println("✓ ALL TESTS PASSED");
        }
    }

    private void setup() throws Exception {
        header("SETUP");

        // Clean up any previous test files
        deleteIfExists(opsLogFile);
        deleteIfExists(repoPath.resolve("test_file.txt"));
        deleteIfExists(repoPath.resolve("test_file_renamed.txt"));
        deleteIfExists(repoPath.resolve("test_delete.txt"));

        // Commit any leftover changes to start clean
        runGit("add", "--all");
        runGit("commit", "-m", "Test cleanup", "--allow-empty");

        // Initialize Warp
        GitExecutorConfig config = GitExecutorConfig.builder()
            .gitExecutable("git")
            .pathSandbox(new SandboxRegistryAllAllowed())
            .build();
        warp = new Warp(config);

        // Create service (DECOUPLED - no UI needed!)
        service = new GitWatchService(warp, opsLogFile, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS"));

        // Add test repo with fast polling
        WatchedRepo repo = new WatchedRepo(
            repoPath,
            "test-repo",
            POLL_INTERVAL_MS,
            DEBOUNCE_MS,
            false  // not paused
        );
        service.addRepo(repo);

        // Start service
        service.start();
        System.out.println("GitWatchService started");
        System.out.println("  Poll interval: " + POLL_INTERVAL_MS + "ms");
        System.out.println("  Debounce: " + DEBOUNCE_MS + "ms");
        System.out.println();

        // Wait a moment for service to initialize
        Thread.sleep(500);
    }

    private void teardown() throws Exception {
        header("TEARDOWN");
        service.stop();
        System.out.println("GitWatchService stopped");

        // Clean up test files
        deleteIfExists(repoPath.resolve("test_file.txt"));
        deleteIfExists(repoPath.resolve("test_file_renamed.txt"));
        deleteIfExists(repoPath.resolve("test_delete.txt"));

        // Commit cleanup
        runGit("add", "--all");
        runGit("commit", "-m", "Test cleanup", "--allow-empty");
    }

    // =========================================================================
    // Test: Modify
    // =========================================================================

    private void testModify() throws Exception {
        header("TEST: MODIFY FILE");

        int initialOpsCount = service.getOperationLog().size();

        // Create and commit a file first
        Path testFile = repoPath.resolve("test_file.txt");
        Files.writeString(testFile, "Initial content\n");
        runGit("add", "test_file.txt");
        runGit("commit", "-m", "Add test file");
        System.out.println("Created and committed: test_file.txt");

        // Now modify it (this should be detected by GitWatch)
        Files.writeString(testFile, "Modified content\n");
        System.out.println("Modified: test_file.txt");

        // Show git status
        System.out.println();
        System.out.println("Git status (porcelain):");
        String status = runGitCapture("status", "--porcelain", "-uall");
        System.out.println("  [" + status.replace("\n", "\\n") + "]");

        // Wait for GitWatch to detect and commit
        System.out.println();
        System.out.println("Waiting " + WAIT_TIME_MS + "ms for GitWatch...");
        Thread.sleep(WAIT_TIME_MS);

        // Check results
        verifyOpsLogEntry(initialOpsCount, "MODIFY", "test_file.txt");
    }

    // =========================================================================
    // Test: Delete
    // =========================================================================

    private void testDelete() throws Exception {
        header("TEST: DELETE FILE");

        int initialOpsCount = service.getOperationLog().size();

        // Create and commit a file to delete
        Path testFile = repoPath.resolve("test_delete.txt");
        Files.writeString(testFile, "File to be deleted\n");
        runGit("add", "test_delete.txt");
        runGit("commit", "-m", "Add file for deletion test");
        System.out.println("Created and committed: test_delete.txt");

        // Delete it (this should be detected by GitWatch)
        Files.delete(testFile);
        System.out.println("Deleted: test_delete.txt");

        // Show git status
        System.out.println();
        System.out.println("Git status (porcelain):");
        String status = runGitCapture("status", "--porcelain", "-uall");
        System.out.println("  [" + status.replace("\n", "\\n") + "]");

        // Parse the status to show how GitWatch will see it
        System.out.println();
        System.out.println("Parsed file paths (what GitWatch extracts):");
        for (String line : status.split("\n")) {
            if (line.length() >= 4) {
                String path = line.substring(3).trim();
                System.out.println("  Line: \"" + line + "\" -> Path: \"" + path + "\"");
            } else if (!line.isBlank()) {
                System.out.println("  Line: \"" + line + "\" -> SKIPPED (length < 4)");
            }
        }

        // Wait for GitWatch to detect and commit
        System.out.println();
        System.out.println("Waiting " + WAIT_TIME_MS + "ms for GitWatch...");
        Thread.sleep(WAIT_TIME_MS);

        // Check results
        verifyOpsLogEntry(initialOpsCount, "DELETE", "test_delete.txt");
    }

    // =========================================================================
    // Test: Rename
    // =========================================================================

    private void testRename() throws Exception {
        header("TEST: RENAME FILE");

        int initialOpsCount = service.getOperationLog().size();

        // Ensure test_file.txt exists and is committed
        Path oldFile = repoPath.resolve("test_file.txt");
        if (!Files.exists(oldFile)) {
            Files.writeString(oldFile, "File to rename\n");
            runGit("add", "test_file.txt");
            runGit("commit", "-m", "Add file for rename test");
        }
        System.out.println("Source file: test_file.txt");

        // Rename it (filesystem rename, not git mv)
        Path newFile = repoPath.resolve("test_file_renamed.txt");
        Files.move(oldFile, newFile);
        System.out.println("Renamed to: test_file_renamed.txt");

        // Show git status
        System.out.println();
        System.out.println("Git status (porcelain):");
        String status = runGitCapture("status", "--porcelain", "-uall");
        System.out.println("  [" + status.replace("\n", "\\n") + "]");

        // Parse the status
        System.out.println();
        System.out.println("Parsed file paths:");
        for (String line : status.split("\n")) {
            if (line.length() >= 4) {
                String path = line.substring(3).trim();
                System.out.println("  Line: \"" + line + "\" -> Path: \"" + path + "\"");
            } else if (!line.isBlank()) {
                System.out.println("  Line: \"" + line + "\" -> SKIPPED (length < 4)");
            }
        }

        // Wait for GitWatch
        System.out.println();
        System.out.println("Waiting " + WAIT_TIME_MS + "ms for GitWatch...");
        Thread.sleep(WAIT_TIME_MS);

        // Check results (rename shows as delete + add)
        verifyOpsLogEntry(initialOpsCount, "RENAME", "test_file.txt", "test_file_renamed.txt");
    }

    // =========================================================================
    // Verification
    // =========================================================================

    private void verifyOpsLogEntry(int initialOpsCount, String scenario, String... expectedFiles) {
        System.out.println();
        System.out.println("─── VERIFICATION ───");

        // Check git log
        System.out.println();
        System.out.println("Recent git commits:");
        String gitLog = runGitCapture("log", "--oneline", "-3");
        for (String line : gitLog.split("\n")) {
            System.out.println("  " + line);
        }

        // Check ops log
        List<OpRecord> ops = service.getOperationLog();
        int newOpsCount = ops.size() - initialOpsCount;

        System.out.println();
        System.out.println("Ops log entries (new): " + newOpsCount);

        if (newOpsCount == 0) {
            System.out.println("  ❌ NO NEW OPS LOG ENTRY!");
            System.out.println();
            System.out.println("  This is the bug. GitWatch committed but didn't log.");
            testsFailed++;
            return;
        }

        // Show the new ops
        for (int i = initialOpsCount; i < ops.size(); i++) {
            OpRecord op = ops.get(i);
            System.out.println();
            System.out.println("  Op #" + i + ":");
            System.out.println("    Type: " + op.type());
            System.out.println("    Summary: " + op.summary());
            System.out.println("    Files: " + op.filePaths());
            System.out.println("    Commands: " + op.commandsExecuted());
        }

        // Check if expected files are present
        OpRecord latestOp = ops.get(ops.size() - 1);
        boolean allFilesFound = true;
        for (String expected : expectedFiles) {
            boolean found = latestOp.filePaths().stream()
                .anyMatch(f -> f.contains(expected));
            if (!found) {
                System.out.println("  ❌ Expected file not in ops log: " + expected);
                allFilesFound = false;
            }
        }

        // Check commands
        boolean hasStatusCmd = latestOp.commandsExecuted().stream()
            .anyMatch(c -> c.contains("status"));
        boolean hasAddCmd = latestOp.commandsExecuted().stream()
            .anyMatch(c -> c.contains("add"));
        boolean hasCommitCmd = latestOp.commandsExecuted().stream()
            .anyMatch(c -> c.contains("commit"));

        if (!hasStatusCmd || !hasAddCmd || !hasCommitCmd) {
            System.out.println("  ❌ Missing commands in ops log!");
            System.out.println("    Has status: " + hasStatusCmd);
            System.out.println("    Has add: " + hasAddCmd);
            System.out.println("    Has commit: " + hasCommitCmd);
            allFilesFound = false;
        }

        System.out.println();
        if (allFilesFound) {
            System.out.println("✓ " + scenario + " TEST PASSED");
            testsPassed++;
        } else {
            System.out.println("❌ " + scenario + " TEST FAILED");
            testsFailed++;
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private void header(String title) {
        System.out.println();
        System.out.println("═".repeat(70));
        System.out.println("  " + title);
        System.out.println("═".repeat(70));
        System.out.println();
    }

    private void deleteIfExists(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (Exception e) {
            // Ignore
        }
    }

    private void runGit(String... args) {
        runGitCapture(args);
    }

    private String runGitCapture(String... args) {
        try {
            ProcessBuilder pb = new ProcessBuilder();
            pb.command().add("git");
            for (String arg : args) {
                pb.command().add(arg);
            }
            pb.directory(repoPath.toFile());
            pb.redirectErrorStream(true);

            Process proc = pb.start();
            StringBuilder output = new StringBuilder();

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(proc.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            proc.waitFor();
            return output.toString().trim();

        } catch (Exception e) {
            return "ERROR: " + e.getMessage();
        }
    }
}
