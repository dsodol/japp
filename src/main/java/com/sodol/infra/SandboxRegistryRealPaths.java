package com.sodol.infra;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Validates and resolves real filesystem paths within sandboxed roots.
 *
 * Unlike {@link SandboxRegistryVirtual} which uses virtual paths (/alias/path),
 * this registry accepts real filesystem paths and validates them against
 * configured roots. Designed for Claude Code MCP tools where the client
 * already knows real paths but access should be restricted.
 *
 * Features:
 * - Accepts absolute paths (C:\project\file.txt) or relative paths (src/Main.java)
 * - Relative paths resolved against configurable current directory
 * - All resolved paths validated against registered roots
 * - Thread-safe: roots can be modified at runtime
 *
 * Security: Uses Path.toRealPath(NOFOLLOW_LINKS) to normalize paths without
 * resolving junctions or symlinks, then startsWith() to verify the result
 * stays within a registered root. Windows junctions are treated as regular directories.
 *
 * Usage:
 * <pre>
 *   SandboxRegistryRealPaths registry = new SandboxRegistryRealPaths();
 *   registry.addRoot("project", Path.of("C:/Users/project"));
 *   registry.setCurrentDirectory(Path.of("C:/Users/project/src"));
 *
 *   Path resolved = registry.resolve("Main.java");        // relative to current dir
 *   Path resolved = registry.resolve("C:/Users/project/data/config.json");  // absolute
 * </pre>
 */
public class SandboxRegistryRealPaths implements SandboxRegistry {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Map<String, Path> roots = new ConcurrentHashMap<>();
    private volatile Path currentDirectory;

    /**
     * Create a sandbox registry with the given roots and current directory.
     *
     * @param currentDirectory Directory for resolving relative paths (null/empty = absolute paths only)
     * @param roots            Allowed filesystem roots as path strings (must be existing directories)
     * @throws IllegalArgumentException if any root is null/empty, not a directory, or cannot be resolved;
     *         or if currentDirectory is not null/empty and not under any root
     */
    public SandboxRegistryRealPaths(String currentDirectory, String[] roots) {
        for (String rootStr : roots) {
            if (rootStr == null || rootStr.isEmpty()) {
                throw new IllegalArgumentException("Root cannot be null or empty");
            }
            Path root = Path.of(rootStr);
            if (!Files.isDirectory(root)) {
                throw new IllegalArgumentException("Not a directory: " + rootStr);
            }
            try {
                Path canonical = toRealPathLenient(root);
                this.roots.put(canonical.toString(), canonical);
            } catch (IOException e) {
                throw new IllegalArgumentException("Cannot resolve: " + rootStr, e);
            }
        }

        if (currentDirectory != null && !currentDirectory.isEmpty()) {
            Path cwd = Path.of(currentDirectory);
            if (!Files.isDirectory(cwd)) {
                throw new IllegalArgumentException("Not a directory: " + currentDirectory);
            }
            try {
                Path canonical = toRealPathLenient(cwd);
                if (!isUnderAnyRoot(canonical)) {
                    throw new IllegalArgumentException("currentDirectory not under any root: " + currentDirectory);
                }
                this.currentDirectory = canonical;
            } catch (IOException e) {
                throw new IllegalArgumentException("Cannot resolve currentDirectory: " + currentDirectory, e);
            }
        }
    }

    /**
     * Add a file root.
     *
     * @param name     Name for this root (for management/display)
     * @param realPath Real filesystem path
     * @throws IllegalArgumentException if name is invalid or path doesn't exist as directory
     */
    public void addRoot(String name, Path realPath) {
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("Root name cannot be null or empty");
        }
        if (realPath == null) {
            throw new IllegalArgumentException("Path cannot be null");
        }
        if (!Files.isDirectory(realPath)) {
            throw new IllegalArgumentException("Path is not a directory: " + realPath);
        }
        try {
            Path canonicalPath = toRealPathLenient(realPath);
            roots.put(name, canonicalPath);
            log.info("Added sandbox root: {} -> {}", name, canonicalPath);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot resolve path: " + realPath, e);
        }
    }

    /**
     * Remove a file root.
     *
     * @param name Root name to remove
     */
    public void removeRoot(String name) {
        Path removed = roots.remove(name);
        if (removed != null) {
            log.info("Removed sandbox root: {}", name);
        }
    }

    /**
     * Clear all roots.
     */
    public void clear() {
        roots.clear();
        currentDirectory = null;
        log.info("Cleared all sandbox roots");
    }

    /**
     * Get names of all registered roots, sorted alphabetically.
     *
     * @return Set of root names (TreeSet)
     */
    public Set<String> getRootNames() {
        return new TreeSet<>(roots.keySet());
    }

    @Override
    public Map<String, Path> getRoots() {
        return new TreeMap<>(roots);
    }

    @Override
    public String getPathHelp() {
        if (roots.isEmpty()) {
            return "Absolute filesystem paths";
        }
        String firstRoot = roots.keySet().iterator().next();
        return "Absolute filesystem paths (e.g., " + firstRoot + "\\file.txt)";
    }

    /**
     * Get the real path for a root name.
     *
     * @param name Root name
     * @return Real path, or null if name not found
     */
    public Path getRootPath(String name) {
        return roots.get(name);
    }

    /**
     * Check if a root name exists.
     *
     * @param name Root name
     * @return true if name is registered
     */
    public boolean hasRoot(String name) {
        return roots.containsKey(name);
    }

    /**
     * Set the current directory for relative path resolution.
     * The directory must be within one of the registered roots.
     *
     * @param dir Directory path
     * @throws IllegalArgumentException if dir is null, not a directory, or outside all roots
     */
    public void setCurrentDirectory(Path dir) {
        if (dir == null) {
            this.currentDirectory = null;
            log.info("Cleared current directory");
            return;
        }
        if (!Files.isDirectory(dir)) {
            throw new IllegalArgumentException("Not a directory: " + dir);
        }
        try {
            Path canonicalDir = toRealPathLenient(dir);
            // Validate it's under a root
            if (!isUnderAnyRoot(canonicalDir)) {
                throw new IllegalArgumentException("Directory not under any registered root: " + dir);
            }
            this.currentDirectory = canonicalDir;
            log.info("Set current directory: {}", canonicalDir);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot resolve directory: " + dir, e);
        }
    }

    /**
     * Get the current directory.
     *
     * @return Current directory, or null if not set
     */
    public Path getCurrentDirectory() {
        return currentDirectory;
    }

    /**
     * Resolve a path to a real filesystem path with sandbox validation.
     *
     * - Absolute paths are used directly
     * - Relative paths are resolved against the current directory
     * - The resolved path must fall within one of the registered roots
     *
     * @param requestedPath Path to resolve (absolute or relative)
     * @return Resolved canonical path
     * @throws SandboxViolationException if path is invalid or escapes all roots
     */
    @Override
    public Path resolve(String requestedPath) throws SandboxViolationException {
        log.debug("resolve() requestedPath='{}', currentDir={}", requestedPath, currentDirectory);

        if (requestedPath == null || requestedPath.isEmpty()) {
            throw new SandboxViolationException("Path cannot be null or empty");
        }

        Path inputPath = Path.of(requestedPath);
        Path fullPath;

        if (inputPath.isAbsolute()) {
            fullPath = inputPath;
        } else {
            // Relative path — resolve against current directory
            if (currentDirectory == null) {
                throw new SandboxViolationException("Cannot resolve relative path: no current directory set");
            }
            fullPath = currentDirectory.resolve(inputPath);
        }

        // Canonicalize
        Path canonicalPath;
        try {
            canonicalPath = toRealPathLenient(fullPath);
            log.debug("resolve() canonicalPath='{}'", canonicalPath);
        } catch (IOException e) {
            log.debug("resolve() toRealPathLenient failed for '{}': {}", fullPath, e.getMessage());
            throw new SandboxViolationException("Invalid path: " + requestedPath);
        }

        // Validate against roots
        if (isUnderAnyRoot(canonicalPath)) {
            log.debug("resolve() success: '{}'", canonicalPath);
            return canonicalPath;
        }

        log.debug("resolve() path '{}' not under any root", canonicalPath);
        throw new SandboxViolationException("Path outside sandbox: " + requestedPath);
    }

    /**
     * Check if a path is under any registered root.
     */
    private boolean isUnderAnyRoot(Path canonicalPath) {
        for (Path root : roots.values()) {
            if (canonicalPath.startsWith(root)) {
                return true;
            }
        }
        return false;
    }
}
