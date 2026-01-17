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
 * Read file contents with optional offset and limit.
 */
public class ReadFileTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "read_file"; }

    @Override
    public List<String> getAffectedPaths() { return path != null ? List.of(path) : List.of(); }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "File path to read");

        ObjectNode offsetProp = props.putObject("offset");
        offsetProp.put("type", "integer");
        offsetProp.put("description", "Line offset (0-based)");

        ObjectNode limitProp = props.putObject("limit");
        limitProp.put("type", "integer");
        limitProp.put("description", "Max lines to read");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("read_file",
            "Read file contents. Optional offset and limit for large files.",
            inputSchema);
    }

    private final SandboxRegistry registry;

    public ReadFileTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("File path to read")
    private String path;

    @JsonProperty
    @JsonPropertyDescription("Line offset (0-based)")
    private Integer offset;

    @JsonProperty
    @JsonPropertyDescription("Max lines to read")
    private Integer limit;

    @Override
    public ToolResult run() {
        log.trace("read_file: path={}, offset={}, limit={}", path, offset, limit);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        int off = offset != null ? offset : 0;
        int lim = limit != null ? limit : Integer.MAX_VALUE;

        try {
            Path realPath = registry.resolve(path);

            if (!Files.exists(realPath)) {
                return ToolResult.error("File not found: " + path);
            }
            if (Files.isDirectory(realPath)) {
                return ToolResult.error("Path is a directory: " + path);
            }

            List<String> lines = Files.readAllLines(realPath);
            int end = Math.min(off + lim, lines.size());
            List<String> subset = lines.subList(Math.min(off, lines.size()), end);

            String content = String.join("\n", subset);
            log.trace("read_file: read {} lines", subset.size());

            notifyExecuted();
            return ToolResult.success(content);

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("read_file error: {}", e.getMessage(), e);
            return ToolResult.error("Read error: " + e.getMessage());
        }
    }
}
