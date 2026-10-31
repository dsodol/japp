package com.sodol.infra;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Validates and resolves virtual paths within sandboxed file roots.
 *
 * MCP servers that expose file operations need to prevent clients from accessing
 * arbitrary filesystem locations. SandboxRegistry provides a shared solution:
 * define allowed directories ("roots") with aliases, then validate all path
 * operations against these boundaries.
 *
 * Virtual path format: /&lt;alias&gt;/&lt;relative_path&gt;
 * Example: "/docs/reports/2024.txt" where "docs" maps to "C:\Users\data\documents"
 *
 * Security: Uses Path.toRealPath(NOFOLLOW_LINKS) to normalize paths without
 * resolving junctions or symlinks, then startsWith() to verify the result
 * stays within the root directory. This prevents traversal attacks like
 * "/docs/../../../etc/passwd". Windows junctions are treated as regular directories.
 *
 * Thread-safe: Roots can be added/removed at runtime (UI configuration).
 *
 * Usage:
 * <pre>
 *   SandboxRegistry registry = this.getApp().getSandboxRegistry();
 *   Path realPath = registry.resolve("/docs/file.txt");  // Throws if invalid
 * </pre>
 */
public class SandboxRegistryVirtual implements SandboxRegistry {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Alias -> real path mapping. LinkedHashMap preserves insertion order for display.
    private final Map<String, Path> roots = new ConcurrentHashMap<>();

    /**
     * Add a file root.
     *
     * @param alias    Virtual name (e.g., "docs"). Must not contain slashes.
     * @param realPath Real filesystem path (e.g., "C:\Users\data\documents")
     * @throws IllegalArgumentException if alias is invalid or path doesn't exist
     */
    public void addRoot(String alias, Path realPath) {
        if (alias == null || alias.isEmpty() || alias.contains("/") || alias.contains("\\")) {
            throw new IllegalArgumentException("Invalid alias: " + alias);
        }
        if (realPath == null) {
            throw new IllegalArgumentException("Path cannot be null");
        }
        if (!Files.isDirectory(realPath)) {
            throw new IllegalArgumentException("Path is not a directory: " + realPath);
        }
        try {
            Path canonicalPath = toRealPathLenient(realPath);
            roots.put(alias, canonicalPath);
            log.info("Added sandbox root: /{} -> {}", alias, canonicalPath);
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot resolve path: " + realPath, e);
        }
    }

    /**
     * Remove a file root.
     *
     * @param alias Virtual name to remove
     */
    public  void removeRoot(String alias) {
        Path removed = roots.remove(alias);
        if (removed != null) {
            log.info("Removed sandbox root: /{}", alias);
        }
    }

    /**
     * Clear all roots.
     */
    public  void clear() {
        roots.clear();
        log.info("Cleared all sandbox roots");
    }

    /**
     * Get list of all root aliases.
     *
     * @return List of aliases in insertion order
     */
    public List<String> getAliases() {
        return new ArrayList<>(roots.keySet());
    }

    @Override
    public Map<String, Path> getRoots() {
        Map<String, Path> result = new LinkedHashMap<>();
        for (Map.Entry<String, Path> e : roots.entrySet()) {
            result.put("/" + e.getKey(), e.getValue());
        }
        return result;
    }

    /**
     * Real path as /alias/relative. Picks the longest matching root, so a root nested
     * inside another maps to its own alias. Falls back to the file name alone if the
     * path is under no root, so a real path never reaches the client.
     */
    @Override
    public String toClientPath(Path realPath) {
        String bestAlias = null;
        Path bestRoot = null;
        for (Map.Entry<String, Path> e : roots.entrySet()) {
            Path root = e.getValue();
            if (realPath.startsWith(root) && (bestRoot == null || root.getNameCount() > bestRoot.getNameCount())) {
                bestAlias = e.getKey();
                bestRoot = root;
            }
        }
        if (bestRoot == null) {
            Path name = realPath.getFileName();
            return name == null ? "" : name.toString();
        }
        String relative = bestRoot.relativize(realPath).toString().replace("\\", "/");
        return relative.isEmpty() ? "/" + bestAlias : "/" + bestAlias + "/" + relative;
    }

    @Override
    public String getPathHelp() {
        if (roots.isEmpty()) {
            return "Path format: /<alias>/<relative_path>";
        }
        String firstAlias = roots.keySet().iterator().next();
        return "Path format: /<alias>/<relative_path> (e.g., /" + firstAlias + "/file.txt)";
    }

    /**
     * Get the real path for an alias.
     *
     * @param alias Root alias
     * @return Real path, or null if alias not found
     */
    public  Path getRootPath(String alias) {
        return roots.get(alias);
    }

    /**
     * Check if an alias exists.
     *
     * @param alias Root alias
     * @return true if alias is registered
     */
    public  boolean hasRoot(String alias) {
        return roots.containsKey(alias);
    }


    /**
     * Resolve a path to a real filesystem path with sandbox validation.
     * The path must fall within one of the registered sandbox roots.
     *
     * @param virtualPath Path to resolve
     * @return Resolved canonical path
     * @throws SandboxViolationException if path escapes all sandbox roots or is invalid
     */
    public Path resolve(String virtualPath) throws SandboxViolationException {
        log.debug("resolve() virtualPath='{}', roots={}", virtualPath, roots.keySet());

        if (!virtualPath.startsWith("/")) {
            log.debug("resolve() path must start with '/': '{}'", virtualPath);
            throw new SandboxViolationException("Invalid path: "+virtualPath);
        }

        String relativePath = virtualPath;

        relativePath = relativePath.substring(1);

        String alias = "";

        int slashIndex = relativePath.indexOf("/");
        if (slashIndex>=0) {
            alias = relativePath.substring(0, slashIndex);
            relativePath = relativePath.substring(slashIndex+1);
        }
        else {
            alias = relativePath;
            relativePath ="";
        }

        Path root = roots.get(alias);

        if (root==null) {
            log.debug("resolve() unknown alias '{}', available: {}", alias, roots.keySet());
            throw new SandboxViolationException("Invalid path: "+virtualPath);
        }

        String rootPath = root.toString();
        if (!root.endsWith(File.separator)) {
            rootPath = rootPath+File.separator;
        }

        Path fullPath = Path.of(rootPath + relativePath);

        Path canonicalPath;
        try {
            canonicalPath = toRealPathLenient(fullPath);
            log.debug("resolve() canonicalPath='{}'", canonicalPath);
        } catch (IOException e) {
            log.debug("resolve() toRealPathLenient failed for '{}': {}", fullPath, e.getMessage());
            throw new SandboxViolationException("Invalid path: "+virtualPath);
        }

        if (canonicalPath.startsWith(root)) {
            log.debug("resolve() success: alias='{}' -> '{}'", alias, canonicalPath);
            return canonicalPath;
        }

        log.debug("resolve() path '{}' escaped root '{}'", canonicalPath, root);
        throw new SandboxViolationException("Path outside sandbox: " + virtualPath);
    }

}
