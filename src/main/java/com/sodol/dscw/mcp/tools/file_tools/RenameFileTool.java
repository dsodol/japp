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

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Rename a file or directory within sandbox boundaries.
 *
 * Only changes the name, not the location. The new name must not contain
 * path separators. Use move_file to relocate items.
 */
public class RenameFileTool extends McpTool implements FileWriteTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private List<String> affectedPaths;

    @Override
    public String getToolName() { return "rename_file"; }

    @Override
    public List<String> getAffectedPaths() { return affectedPaths; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Path to file or directory to rename");

        ObjectNode nameProp = props.putObject("newName");
        nameProp.put("type", "string");
        nameProp.put("description", "New name (just the name, not full path)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path").add("newName");

        return new ToolSchema("rename_file",
            "Rename a file or directory. Only changes the name, not the location. Fails if new name already exists.",
            inputSchema, new ToolSchema.Hints(false, false, false, false));
    }

    private final SandboxRegistry registry;

    public RenameFileTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Path to file or directory to rename")
    private String path;

    @JsonProperty(required = true)
    @JsonPropertyDescription("New name (just the name, not full path)")
    private String newName;

    @Override
    public ToolResult run() {
        log.trace("rename_file: path={}, newName={}", path, newName);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }
        if (path == null || path.isEmpty()) {
            return ToolResult.error("Path is required");
        }
        if (newName == null || newName.isEmpty()) {
            return ToolResult.error("New name is required");
        }
        if (newName.contains("/") || newName.contains("\\")) {
            return ToolResult.error("New name cannot contain path separators. Use move_file to change location.");
        }

        try {
            Path srcPath = registry.resolve(path);

            if (!Files.exists(srcPath)) {
                return ToolResult.error("Path not found: " + path);
            }

            Path dstPath = srcPath.getParent().resolve(newName);

            if (Files.exists(dstPath)) {
                return ToolResult.error("A file or directory with that name already exists");
            }

            Files.move(srcPath, dstPath);
            // Construct virtual path for the renamed file
            String parentPath = path.substring(0, path.lastIndexOf('/') + 1);
            this.affectedPaths = List.of(parentPath + newName);
            notifyExecuted();
            return ToolResult.success("Renamed: " + srcPath.getFileName() + " -> " + newName);

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            return ToolResult.error(e.getMessage());
        }
    }
}
