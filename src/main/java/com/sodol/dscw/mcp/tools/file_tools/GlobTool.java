package com.sodol.dscw.mcp.tools.file_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Find files matching a glob pattern.
 */
public class GlobTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "glob"; }

    @Override
    public List<String> getAffectedPaths() { return path != null ? List.of(path) : List.of(); }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode patternProp = props.putObject("pattern");
        patternProp.put("type", "string");
        patternProp.put("description", "Glob pattern (e.g., **/*.java)");

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Base directory (default: current)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("pattern");

        return new ToolSchema("glob",
            "Find files matching a glob pattern.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    private final SandboxRegistry registry;

    public GlobTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Glob pattern (e.g., **/*.java)")
    private String pattern;

    @JsonProperty
    @JsonPropertyDescription("Base directory (default: current)")
    private String path;

    @Override
    public ToolResult run() {
        log.trace("glob: pattern={}, path={}", pattern, path);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        String basePath = path != null ? path : ".";

        try {
            Path realPath = registry.resolve(basePath);

            if (!Files.exists(realPath)) {
                return ToolResult.error("Base path not found: " + basePath);
            }

            PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + pattern);
            List<String> matches = new ArrayList<>();

            try (Stream<Path> paths = Files.walk(realPath)) {
                paths.filter(p -> matcher.matches(realPath.relativize(p)))
                    .forEach(p -> {
                        // Return path relative to base, prefixed with base path
                        String relative = realPath.relativize(p).toString().replace("\\", "/");
                        String virtualPath = basePath.equals(".") ? relative : basePath + "/" + relative;
                        matches.add(virtualPath);
                    });
            }

            log.trace("glob: found {} matches", matches.size());

            ArrayNode result = JSON.createArrayNode();
            matches.forEach(result::add);

            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("glob error: {}", e.getMessage(), e);
            return ToolResult.error("Glob error: " + e.getMessage());
        }
    }
}
