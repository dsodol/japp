package com.sodol.infra;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Validates and resolves paths within sandboxed file roots.
 *
 * Usage:
 * <pre>
 *   Path realPath = registry.resolve("/docs/file.txt");  // Throws if invalid
 * </pre>
 */
public interface SandboxRegistry {

    /**
     * Resolve path to its canonical form, whether or not the file exists.
     * Uses toRealPath() which normalizes the path and resolves symlinks.
     * If the file doesn't exist, extracts the resolved path from the exception.
     *
     * @param path Path to resolve
     * @return Canonical path
     * @throws IOException if path is invalid
     */
    default Path toRealPathLenient(Path path) throws IOException {
        try {
            return path.toRealPath();
        } catch (NoSuchFileException e) {
            return Path.of(e.getFile());
        }
    }

    /**
     * Resolve a path to a real filesystem path with sandbox validation.
     * The path must fall within one of the registered sandbox roots.
     *
     * @param requestedPath Path to resolve
     * @return Resolved canonical path
     * @throws SandboxViolationException if path escapes all sandbox roots or is invalid
     */
    Path resolve(String requestedPath) throws SandboxViolationException;

    /**
     * Get all registered roots.
     *
     * @return Map of root name/alias to real path. Returns a defensive copy.
     */
    Map<String, Path> getRoots();

    /**
     * Get path format help text for tool descriptions.
     * Includes format explanation and example.
     *
     * @return Help text describing the path format for this registry type
     */
    String getPathHelp();
}
