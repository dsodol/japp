package com.sodol.dscw.mcp.tools.env_tools;

import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.infra.SandboxRegistry;
import com.sodol.infra.SandboxRegistryRealPaths;
import com.sodol.infra.SandboxRegistryVirtual;
import com.sodol.infra.SandboxViolationException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Path handling shared by the env tools, so each tool works with either registry kind.
 * <p>
 * A real-path registry (HR sessions, DevMcp) has a current directory, which is the default
 * project when the client gives no 'path'. A virtual registry (Redaktor) has several /alias
 * roots and no default, so the client must name the project, and real paths in tool output
 * are shown to the client as /alias paths.
 */
final class EnvToolPaths {

    static final String PATH_DESCRIPTION =
        "Project root path. Optional when the server has a default project; " +
        "required on servers with /alias paths (e.g. /japp)";

    private EnvToolPaths() {}

    /**
     * The project directory: 'path' when given, otherwise the registry's current directory.
     *
     * @throws IOException with a client-readable message when 'path' is invalid or missing
     */
    static Path projectDir(SandboxRegistry registry, String path) throws IOException {
        if (path != null && !path.isEmpty()) {
            Path dir;
            try {
                dir = registry.resolve(path);
            } catch (SandboxViolationException e) {
                throw new IOException("Path not allowed: " + path + ". Must be under allowed roots.");
            }
            if (!Files.isDirectory(dir)) {
                throw new IOException("Path is not a directory: " + path);
            }
            return dir;
        }
        if (registry instanceof SandboxRegistryRealPaths real && real.getCurrentDirectory() != null) {
            return real.getCurrentDirectory();
        }
        throw new IOException("path parameter is required. " + registry.getPathHelp());
    }

    /**
     * A file argument: either relative to the project directory, or a full path in the
     * registry's own format (/alias/... or C:\...). The result must stay inside a sandbox root.
     *
     * @throws IOException with a client-readable message when the file is outside the sandbox
     */
    static Path file(SandboxRegistry registry, Path projectDir, String file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IOException("File path is empty");
        }
        try {
            if (file.startsWith("/") || file.startsWith("\\") || Path.of(file).isAbsolute()) {
                return registry.resolve(file);
            }
            // normalize() first: for a file that does not exist yet, toRealPathLenient returns
            // the path as given, so '..' segments must be removed before the root check
            Path candidate = registry.toRealPathLenient(projectDir.resolve(file).normalize());
            for (Path root : registry.getRoots().values()) {
                if (candidate.startsWith(root)) {
                    return candidate;
                }
            }
            throw new IOException("Path outside sandbox: " + file);
        } catch (SandboxViolationException e) {
            throw new IOException(e.getMessage());
        } catch (InvalidPathException e) {
            throw new IOException("Invalid path: " + file);
        }
    }

    /**
     * Text as the client should see it. Under a virtual registry every real root path
     * becomes its /alias, so real filesystem paths never reach the client.
     */
    static String forClient(SandboxRegistry registry, String text) {
        if (text == null || !(registry instanceof SandboxRegistryVirtual)) {
            return text;
        }
        // Longest root first, so a root nested inside another maps to its own alias
        List<Map.Entry<String, Path>> roots = new ArrayList<>(registry.getRoots().entrySet());
        roots.sort(Comparator.comparingInt((Map.Entry<String, Path> e) -> e.getValue().toString().length()).reversed());
        for (Map.Entry<String, Path> root : roots) {
            text = text.replace(root.getValue().toString(), root.getKey());
        }
        return text;
    }

    static ToolResult forClient(SandboxRegistry registry, ToolResult result) {
        return new ToolResult(result.success(), forClient(registry, result.text()));
    }
}
