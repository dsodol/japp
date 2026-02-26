package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sodol.infra.SandboxRegistry;
import com.sodol.infra.SandboxViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Test utility: creates a Windows junction and tests three path resolution
 * strategies through SandboxRegistry.resolve() logic.
 *
 * Strategies:
 *   1. toRealPath()                        — current behavior
 *   2. toRealPath(NOFOLLOW_LINKS)          — symlink-aware variant
 *   3. toAbsolutePath().normalize()        — no filesystem access
 *
 * Each strategy is implemented as a standalone SandboxRegistry with resolve()
 * logic matching SandboxRegistryVirtual, but using the strategy for both
 * root storage and path resolution.
 */
public class TestJunctionPaths {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, TestJunctionPaths.class, Level.INFO);
        log.info("PID: {}", ProcessHandle.current().pid());

        Path testBase = WORKING_DIR.resolve("data_runtime").resolve("test_junction_paths");
        Path realDir = testBase.resolve("real_dir");
        Path junctionDir = testBase.resolve("junction_dir");
        Path helloFile = realDir.resolve("hello.txt");

        // External target: sibling to testBase, so it's OUTSIDE the sandbox root
        Path externalTarget = WORKING_DIR.resolve("data_runtime").resolve("test_junction_external");
        Path externalFile = externalTarget.resolve("external.txt");
        Path externalJunction = testBase.resolve("external_junction");

        try {
            // --- Setup ---
            log.info("=== SETUP ===");
            setupTestDirectory(testBase, realDir, junctionDir, helloFile,
                    externalTarget, externalFile, externalJunction);

            // --- Define test cases ---
            String[][] testCases = {
                {"1", "File through real dir",            "/test/real_dir/hello.txt"},
                {"2", "File through junction",            "/test/junction_dir/hello.txt"},
                {"3", "Real dir itself",                  "/test/real_dir"},
                {"4", "Junction dir itself",              "/test/junction_dir"},
                {"5", ".. inside root (valid)",           "/test/real_dir/../real_dir/hello.txt"},
                {"6", ".. through junction (valid)",      "/test/junction_dir/../real_dir/hello.txt"},
                {"7", ".. escaping root (invalid)",       "/test/real_dir/../../something"},
                {"8", "Non-existent through real dir",    "/test/real_dir/nonexistent.txt"},
                {"9", "Non-existent through junction",    "/test/junction_dir/nonexistent.txt"},
                {"10", "File through external junction",   "/test/external_junction/external.txt"},
                {"11", "External junction dir itself",     "/test/external_junction"},
                {"12", "Non-existent through ext junction","/test/external_junction/nonexistent.txt"},
            };

            // --- Run all three strategies ---
            SandboxRegistry[] registries = {
                new RegistryToRealPath(testBase),
                new RegistryNoFollowLinks(testBase),
                new RegistryNormalize(testBase),
            };

            for (SandboxRegistry registry : registries) {
                String label = registry.getClass().getSimpleName();
                log.info("");
                log.info("====== {} ======", label);

                Map<String, Path> roots = registry.getRoots();
                for (Map.Entry<String, Path> entry : roots.entrySet()) {
                    log.info("Root stored: {} -> {}", entry.getKey(), entry.getValue());
                }

                runResolveTests(label, registry, testCases);
                runListDirTest(label, registry, "13", "/test/junction_dir", "real_dir");
                runListDirTest(label, registry, "14", "/test/external_junction", "test_junction_external");
            }

            log.info("");
            log.info("Startup complete");
        } finally {
            // --- Cleanup ---
            cleanup(junctionDir, externalJunction, testBase, externalTarget);
        }
    }


    // ========================================================================
    // Setup and cleanup
    // ========================================================================

    private static void setupTestDirectory(Path testBase, Path realDir, Path junctionDir, Path helloFile,
                                           Path externalTarget, Path externalFile, Path externalJunction)
            throws IOException, InterruptedException {

        // Clean up previous runs
        if (Files.exists(externalJunction)) {
            removeJunction(externalJunction);
        }
        if (Files.exists(junctionDir)) {
            removeJunction(junctionDir);
        }
        if (Files.exists(testBase)) {
            deleteRecursive(testBase);
        }
        if (Files.exists(externalTarget)) {
            deleteRecursive(externalTarget);
        }

        // Create real_dir with a file inside the root
        Files.createDirectories(realDir);
        log.trace("Created directory: {}", realDir);
        Files.writeString(helloFile, "hello from junction test");
        log.trace("Created file: {}", helloFile);

        // Create external target OUTSIDE the root (sibling directory)
        Files.createDirectories(externalTarget);
        log.trace("Created external directory: {}", externalTarget);
        Files.writeString(externalFile, "hello from external target");
        log.trace("Created external file: {}", externalFile);

        // Junction inside root -> real_dir (target inside root)
        createJunction(junctionDir, realDir);
        log.info("Created junction (internal): {} -> {}", junctionDir, realDir);

        // Junction inside root -> external target (target OUTSIDE root)
        createJunction(externalJunction, externalTarget);
        log.info("Created junction (external): {} -> {}", externalJunction, externalTarget);

        // Verify
        log.info("Internal junction exists: {}", Files.exists(junctionDir));
        log.info("File through internal junction: {}", Files.exists(junctionDir.resolve("hello.txt")));
        log.info("External junction exists: {}", Files.exists(externalJunction));
        log.info("File through external junction: {}", Files.exists(externalJunction.resolve("external.txt")));
    }

    private static void createJunction(Path junction, Path target) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder("cmd", "/c", "mklink", "/J",
                junction.toString(), target.toString());
        pb.inheritIO();
        Process proc = pb.start();
        int exitCode = proc.waitFor();
        if (exitCode != 0) {
            throw new IOException("mklink /J failed with exit code " + exitCode);
        }
    }

    private static void cleanup(Path junctionDir, Path externalJunction, Path testBase, Path externalTarget) {
        log.info("");
        log.info("=== CLEANUP ===");
        try {
            // Remove junctions first (before deleting dirs they live in)
            if (Files.exists(externalJunction)) {
                removeJunction(externalJunction);
                log.info("Removed junction: {}", externalJunction);
            }
            if (Files.exists(junctionDir)) {
                removeJunction(junctionDir);
                log.info("Removed junction: {}", junctionDir);
            }
            deleteRecursive(testBase);
            log.info("Removed test directory: {}", testBase);
            deleteRecursive(externalTarget);
            log.info("Removed external target: {}", externalTarget);
        } catch (Exception e) {
            log.error("Cleanup failed: {}", e.getMessage(), e);
        }
    }

    private static void removeJunction(Path junctionDir) throws IOException, InterruptedException {
        // rmdir removes the junction without deleting the target contents
        ProcessBuilder pb = new ProcessBuilder("cmd", "/c", "rmdir", junctionDir.toString());
        pb.inheritIO();
        Process proc = pb.start();
        proc.waitFor();
    }

    private static void deleteRecursive(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted((a, b) -> b.toString().compareTo(a.toString()))
                .forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (IOException e) { /* ignore */ }
                });
        }
    }


    // ========================================================================
    // Test runners
    // ========================================================================

    private static void runResolveTests(String label, SandboxRegistry registry, String[][] testCases) {
        for (String[] tc : testCases) {
            String num = tc[0];
            String desc = tc[1];
            String virtualPath = tc[2];

            log.info("--- Test {}: {} ---", num, desc);
            try {
                Path resolved = registry.resolve(virtualPath);
                log.info("  {} -> {}  OK", virtualPath, resolved);
            } catch (SandboxViolationException e) {
                log.info("  {} -> SANDBOX VIOLATION: {}", virtualPath, e.getMessage());
            }
        }
    }

    private static void runListDirTest(String label, SandboxRegistry registry,
                                       String testNum, String virtualPath, String leakMarker) {
        log.info("--- Test {}: list_dir simulation ({}, leak marker='{}') ---", testNum, virtualPath, leakMarker);
        try {
            Path resolved = registry.resolve(virtualPath);
            log.info("  resolve({}) = {}", virtualPath, resolved);

            if (!Files.isDirectory(resolved)) {
                log.info("  Resolved path is not a directory, skipping Files.list()");
                return;
            }

            try (Stream<Path> entries = Files.list(resolved)) {
                entries.forEach(entry -> {
                    String fullPath = entry.toString();
                    String fileName = entry.getFileName().toString();
                    boolean leaksTarget = fullPath.contains(leakMarker);
                    log.info("  child: {}  (filename: {})  leaks_target_path: {}",
                            fullPath, fileName, leaksTarget);
                });
            }
        } catch (SandboxViolationException e) {
            log.info("  Cannot test: resolve failed with: {}", e.getMessage());
        } catch (IOException e) {
            log.info("  Cannot test: Files.list() failed with: {}", e.getMessage());
        }
    }


    // ========================================================================
    // Three registry implementations
    // ========================================================================

    /**
     * Strategy 1: toRealPath() — current SandboxRegistryVirtual behavior.
     * Resolves junctions and symlinks to physical targets.
     */
    static class RegistryToRealPath implements SandboxRegistry {
        private final Map<String, Path> roots = new LinkedHashMap<>();

        RegistryToRealPath(Path testDir) throws IOException {
            Path canonical = testDir.toRealPath();
            roots.put("test", canonical);
        }

        @Override
        public Path resolve(String virtualPath) throws SandboxViolationException {
            return resolveVirtual(virtualPath, roots, this::resolvePath);
        }

        private Path resolvePath(Path path) throws IOException {
            try {
                return path.toRealPath();
            } catch (NoSuchFileException e) {
                return Path.of(e.getFile());
            }
        }

        @Override public Map<String, Path> getRoots() {
            Map<String, Path> result = new LinkedHashMap<>();
            for (Map.Entry<String, Path> e : roots.entrySet())
                result.put("/" + e.getKey(), e.getValue());
            return result;
        }

        @Override public String getPathHelp() { return "toRealPath"; }
    }

    /**
     * Strategy 2: toRealPath(NOFOLLOW_LINKS) — skips symlinks but
     * may or may not skip junctions on Windows (that's what we're testing).
     */
    static class RegistryNoFollowLinks implements SandboxRegistry {
        private final Map<String, Path> roots = new LinkedHashMap<>();

        RegistryNoFollowLinks(Path testDir) throws IOException {
            Path canonical = testDir.toRealPath(LinkOption.NOFOLLOW_LINKS);
            roots.put("test", canonical);
        }

        @Override
        public Path resolve(String virtualPath) throws SandboxViolationException {
            return resolveVirtual(virtualPath, roots, this::resolvePath);
        }

        private Path resolvePath(Path path) throws IOException {
            try {
                return path.toRealPath(LinkOption.NOFOLLOW_LINKS);
            } catch (NoSuchFileException e) {
                return Path.of(e.getFile());
            }
        }

        @Override public Map<String, Path> getRoots() {
            Map<String, Path> result = new LinkedHashMap<>();
            for (Map.Entry<String, Path> e : roots.entrySet())
                result.put("/" + e.getKey(), e.getValue());
            return result;
        }

        @Override public String getPathHelp() { return "toRealPath(NOFOLLOW_LINKS)"; }
    }

    /**
     * Strategy 3: toAbsolutePath().normalize() — no filesystem access,
     * no junction/symlink resolution.
     */
    static class RegistryNormalize implements SandboxRegistry {
        private final Map<String, Path> roots = new LinkedHashMap<>();

        RegistryNormalize(Path testDir) {
            Path canonical = testDir.toAbsolutePath().normalize();
            roots.put("test", canonical);
        }

        @Override
        public Path resolve(String virtualPath) throws SandboxViolationException {
            return resolveVirtual(virtualPath, roots, this::resolvePath);
        }

        private Path resolvePath(Path path) {
            return path.toAbsolutePath().normalize();
        }

        @Override public Map<String, Path> getRoots() {
            Map<String, Path> result = new LinkedHashMap<>();
            for (Map.Entry<String, Path> e : roots.entrySet())
                result.put("/" + e.getKey(), e.getValue());
            return result;
        }

        @Override public String getPathHelp() { return "normalize"; }
    }


    // ========================================================================
    // Shared resolve logic (mirrors SandboxRegistryVirtual.resolve)
    // ========================================================================

    @FunctionalInterface
    interface PathResolver {
        Path resolve(Path path) throws IOException;
    }

    /**
     * Resolve logic identical to SandboxRegistryVirtual.resolve(),
     * but using a pluggable PathResolver for the canonicalization step.
     */
    private static Path resolveVirtual(String virtualPath, Map<String, Path> roots,
                                       PathResolver resolver) throws SandboxViolationException {
        if (!virtualPath.startsWith("/")) {
            throw new SandboxViolationException("Invalid path: " + virtualPath);
        }

        String relativePath = virtualPath.substring(1);
        String alias;

        int slashIndex = relativePath.indexOf("/");
        if (slashIndex >= 0) {
            alias = relativePath.substring(0, slashIndex);
            relativePath = relativePath.substring(slashIndex + 1);
        } else {
            alias = relativePath;
            relativePath = "";
        }

        Path root = roots.get(alias);
        if (root == null) {
            throw new SandboxViolationException("Invalid path: " + virtualPath);
        }

        String rootPath = root.toString();
        if (!root.endsWith(File.separator)) {
            rootPath = rootPath + File.separator;
        }

        Path fullPath = Path.of(rootPath + relativePath);

        Path canonicalPath;
        try {
            canonicalPath = resolver.resolve(fullPath);
        } catch (IOException e) {
            throw new SandboxViolationException("Invalid path: " + virtualPath);
        }

        if (canonicalPath.startsWith(root)) {
            return canonicalPath;
        }

        throw new SandboxViolationException("Path outside sandbox: " + virtualPath);
    }
}
