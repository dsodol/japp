package com.sodol.dscw.mcp.tools.file_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.FileReadTool;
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
 * Check if a path exists and return its type.
 */
public class FileExistsTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "file_exists"; }

    @Override
    public List<String> getAffectedPaths() { return path != null ? List.of(path) : List.of(); }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Path to check");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("file_exists",
            "Check if a path exists and its type.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    private final SandboxRegistry registry;

    public FileExistsTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Path to check")
    private String path;

    @Override
    public ToolResult run() {
        log.trace("file_exists: path={}", path);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        try {
            Path realPath = registry.resolve(path);
            boolean exists = Files.exists(realPath);
            String type = "none";
            if (exists) {
                type = Files.isDirectory(realPath) ? "dir" : "file";
            }

            log.trace("file_exists: exists={}, type={}", exists, type);

            ObjectNode result = JSON.createObjectNode();
            result.put("exists", exists);
            result.put("type", type);
            result.put("path", path);

            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("file_exists error: {}", e.getMessage(), e);
            return ToolResult.error("Error: " + e.getMessage());
        }
    }
}
