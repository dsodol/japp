package com.sodol.dscw.mcp.tools.file_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.FileWriteTool;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistry;
import com.sodol.infra.SandboxViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Delete a file or directory within sandbox boundaries.
 *
 * For directories on Windows, uses native rmdir /s /q for fast deletion.
 * For files or on other systems, uses Java Files.delete().
 */
public class DeleteFileTool extends McpTool implements FileWriteTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final boolean IS_WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");

    private List<String> affectedPaths;

    @Override
    public String getToolName() { return "delete_file"; }

    @Override
    public List<String> getAffectedPaths() { return affectedPaths; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Path to file or directory to delete");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("delete_file",
            "Delete a file or directory. Directories are deleted recursively. This is permanent deletion (not recycle bin).",
            inputSchema, new ToolSchema.Hints(false, true, true, false));
    }

    private final SandboxRegistry registry;

    public DeleteFileTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Path to file or directory to delete")
    private String path;

    @Override
    public ToolResult run() {
        log.trace("delete_file: path={}", path);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }
        if (path == null || path.isEmpty()) {
            return ToolResult.error("Path is required");
        }

        try {
            Path realPath = registry.resolve(path);

            if (!Files.exists(realPath)) {
                return ToolResult.error("Not found: " + path);
            }

            boolean isDir = Files.isDirectory(realPath);

            if (isDir) {
                deleteDirectory(realPath);
            } else {
                Files.delete(realPath);
            }

            this.affectedPaths = List.of(path);
            notifyExecuted();
            return ToolResult.success("Deleted " + (isDir ? "directory" : "file") + ": " + path);

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("Delete failed: {}", e.getMessage(), e);
            return ToolResult.error("Delete failed: " + e.getMessage());
        }
    }

    /**
     * Delete a directory.
     * On Windows, uses native rmdir /s /q for speed.
     * On other systems, uses Java recursive deletion.
     */
    private void deleteDirectory(Path dir) throws IOException, InterruptedException {
        if (IS_WINDOWS) {
            deleteDirectoryWindows(dir);
        } else {
            deleteDirectoryJava(dir);
        }
    }

    /**
     * Fast Windows directory deletion using native rmdir.
     */
    private void deleteDirectoryWindows(Path dir) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(
            "cmd", "/c", "rmdir", "/s", "/q", dir.toString()
        );
        pb.redirectErrorStream(true);
        Process process = pb.start();

        boolean completed = process.waitFor(60, TimeUnit.SECONDS);
        if (!completed) {
            process.destroyForcibly();
            throw new IOException("Delete timed out after 60 seconds");
        }

        int exitCode = process.exitValue();
        if (exitCode != 0) {
            String output = new String(process.getInputStream().readAllBytes());
            throw new IOException("rmdir failed (exit " + exitCode + "): " + output.trim());
        }

        // Verify deletion
        if (Files.exists(dir)) {
            throw new IOException("Directory still exists after rmdir");
        }
    }

    /**
     * Java recursive directory deletion (for non-Windows or fallback).
     */
    private void deleteDirectoryJava(Path dir) throws IOException {
        try (var walk = Files.walk(dir)) {
            walk.sorted((a, b) -> -a.compareTo(b))  // Deepest first
                .forEach(p -> {
                    try {
                        Files.delete(p);
                    } catch (IOException e) {
                        throw new RuntimeException("Failed to delete: " + p, e);
                    }
                });
        }
    }
}
