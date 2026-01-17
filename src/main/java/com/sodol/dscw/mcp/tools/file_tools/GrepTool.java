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

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Search file contents for a regex pattern.
 */
public class GrepTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "grep"; }

    @Override
    public List<String> getAffectedPaths() { return path != null ? List.of(path) : List.of(); }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode patternProp = props.putObject("pattern");
        patternProp.put("type", "string");
        patternProp.put("description", "Regex pattern to search");

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "File or directory to search");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("pattern").add("path");

        return new ToolSchema("grep",
            "Search file contents for a regex pattern.",
            inputSchema);
    }

    private final SandboxRegistry registry;

    public GrepTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Regex pattern to search")
    private String pattern;

    @JsonProperty(required = true)
    @JsonPropertyDescription("File or directory to search")
    private String path;

    @Override
    public ToolResult run() {
        log.trace("grep: pattern={}, path={}", pattern, path);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        try {
            Pattern regex = Pattern.compile(pattern);
            Path realPath = registry.resolve(path);

            if (!Files.exists(realPath)) {
                return ToolResult.error("Path not found: " + path);
            }

            ArrayNode results = JSON.createArrayNode();

            if (Files.isDirectory(realPath)) {
                try (Stream<Path> paths = Files.walk(realPath)) {
                    paths.filter(Files::isRegularFile)
                        .forEach(file -> grepFile(file, regex, results));
                }
            } else {
                grepFile(realPath, regex, results);
            }

            log.trace("grep: found {} matches", results.size());

            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(results));

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("grep error: {}", e.getMessage(), e);
            return ToolResult.error("Grep error: " + e.getMessage());
        }
    }

    private void grepFile(Path file, Pattern pattern, ArrayNode results) {
        try {
            List<String> lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                Matcher m = pattern.matcher(line);
                if (m.find()) {
                    ObjectNode match = JSON.createObjectNode();
                    // Use input path for files, or relative path within directory
                    match.put("file", file.toString().replace("\\", "/"));
                    match.put("line", i + 1);
                    match.put("content", line.trim());
                    results.add(match);
                }
            }
        } catch (IOException e) {
            // Skip files we can't read
        }
    }
}
