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
import java.util.function.Consumer;

/**
 * Copy a file or directory within sandbox boundaries.
 *
 * Copies files or directories recursively. Both source and destination
 * must be within configured file roots. Fails if destination already exists.
 */
public class CopyFileTool extends McpTool implements FileWriteTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private List<String> affectedPaths;

    @Override
    public String getToolName() { return "copy_file"; }

    @Override
    public List<String> getAffectedPaths() { return affectedPaths; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode sourceProp = props.putObject("source");
        sourceProp.put("type", "string");
        sourceProp.put("description", "Source path (file or directory)");

        ObjectNode destProp = props.putObject("destination");
        destProp.put("type", "string");
        destProp.put("description", "Destination path");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("source").add("destination");

        return new ToolSchema("copy_file",
            "Copy a file or directory. Directories are copied recursively. Fails if destination already exists.",
            inputSchema, new ToolSchema.Hints(false, false, true, false));
    }

    private final SandboxRegistry registry;

    public CopyFileTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Source path (file or directory)")
    private String source;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Destination path")
    private String destination;

    @Override
    public ToolResult run() {
        log.trace("copy_file: source={}, destination={}", source, destination);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }
        if (source == null || source.isEmpty()) {
            return ToolResult.error("Source path is required");
        }
        if (destination == null || destination.isEmpty()) {
            return ToolResult.error("Destination path is required");
        }

        try {
            Path srcPath = registry.resolve(source);
            Path dstPath = registry.resolve(destination);

            if (!Files.exists(srcPath)) {
                return ToolResult.error("Source not found: " + source);
            }
            if (Files.exists(dstPath)) {
                return ToolResult.error("Destination already exists: " + destination);
            }

            // Create parent directories
            Files.createDirectories(dstPath.getParent());

            if (Files.isDirectory(srcPath)) {
                // Copy directory recursively
                try (var walk = Files.walk(srcPath)) {
                    walk.forEach(src -> {
                        try {
                            Path dst = dstPath.resolve(srcPath.relativize(src));
                            if (Files.isDirectory(src)) {
                                Files.createDirectories(dst);
                            } else {
                                Files.copy(src, dst);
                            }
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    });
                }
                this.affectedPaths = List.of(destination);
                notifyExecuted();
                return ToolResult.success("Copied directory: " + source + " -> " + destination);
            } else {
                Files.copy(srcPath, dstPath);
                this.affectedPaths = List.of(destination);
                notifyExecuted();
                return ToolResult.success("Copied file: " + source + " -> " + destination);
            }

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (RuntimeException e) {
            if (e.getCause() instanceof IOException) {
                return ToolResult.error("Copy failed: " + e.getCause().getMessage());
            }
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            return ToolResult.error(e.getMessage());
        }
    }
}
