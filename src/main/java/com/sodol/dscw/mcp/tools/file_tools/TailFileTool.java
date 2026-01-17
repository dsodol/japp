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
import java.util.regex.Pattern;

/**
 * Read lines from end of file (for log tailing).
 * Returns content and total_lines for polling support.
 */
public class TailFileTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "tail_file"; }

    @Override
    public List<String> getAffectedPaths() { return path != null ? List.of(path) : List.of(); }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "File path to tail");

        ObjectNode linesProp = props.putObject("lines");
        linesProp.put("type", "integer");
        linesProp.put("description", "Number of lines from end (default: 50)");

        ObjectNode afterLineProp = props.putObject("after_line");
        afterLineProp.put("type", "integer");
        afterLineProp.put("description", "Only return lines after this line number (for polling)");

        ObjectNode patternProp = props.putObject("pattern");
        patternProp.put("type", "string");
        patternProp.put("description", "Regex pattern to filter lines (optional)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("tail_file",
            "Read lines from end of file (for log tailing). Returns content and total_lines for polling support.",
            inputSchema);
    }

    private final SandboxRegistry registry;

    public TailFileTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("File path to tail")
    private String path;

    @JsonProperty
    @JsonPropertyDescription("Number of lines from end (default: 50)")
    private Integer lines;

    @JsonProperty
    @JsonPropertyDescription("Only return lines after this line number (for polling)")
    private Integer after_line;

    @JsonProperty
    @JsonPropertyDescription("Regex pattern to filter lines (optional)")
    private String pattern;

    @Override
    public ToolResult run() {
        log.trace("tail_file: path={}, lines={}, after_line={}, pattern={}", path, lines, after_line, pattern);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        int numLines = lines != null ? lines : 50;
        int afterLine = after_line != null ? after_line : -1;

        try {
            Path realPath = registry.resolve(path);

            if (!Files.exists(realPath)) {
                return ToolResult.error("File not found: " + path);
            }
            if (Files.isDirectory(realPath)) {
                return ToolResult.error("Path is a directory: " + path);
            }

            List<String> allLines = Files.readAllLines(realPath);
            int totalLines = allLines.size();

            // Determine which lines to return
            List<String> resultLines;
            if (afterLine >= 0) {
                // Polling mode: return lines after the specified line number
                if (afterLine >= totalLines) {
                    resultLines = List.of();
                } else {
                    resultLines = allLines.subList(afterLine, totalLines);
                }
            } else {
                // Tail mode: return last N lines
                int start = Math.max(0, totalLines - numLines);
                resultLines = allLines.subList(start, totalLines);
            }

            // Apply pattern filter if specified
            int matchedLines = resultLines.size();
            if (pattern != null && !pattern.isEmpty()) {
                Pattern regex = Pattern.compile(pattern);
                resultLines = resultLines.stream()
                    .filter(line -> regex.matcher(line).find())
                    .toList();
                matchedLines = resultLines.size();
            }

            // Build JSON response
            ObjectNode result = JSON.createObjectNode();
            result.put("content", String.join("\n", resultLines));
            result.put("total_lines", totalLines);
            if (pattern != null) {
                result.put("matched_lines", matchedLines);
            }

            log.trace("tail_file: returned {} lines, total={}", resultLines.size(), totalLines);

            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("tail_file error: {}", e.getMessage(), e);
            return ToolResult.error("Tail error: " + e.getMessage());
        }
    }
}
