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

import java.io.BufferedReader;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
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
    private static final int DEFAULT_MAX_BYTES = 100 * 1024;  // 100 KB cap on result content
    private static final int MAX_LINE_LEN = 2000;            // per-line truncation
    private static final int RESULT_LINE_CAP = 5000;         // max lines buffered in after_line (poll) mode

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

        ObjectNode maxBytesProp = props.putObject("max_bytes");
        maxBytesProp.put("type", "integer");
        maxBytesProp.put("description", "Max size of the returned content in bytes (default 102400). "
            + "Most recent lines are kept; older ones are dropped with a truncation flag.");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("tail_file",
            "Read lines from end of file (for log tailing). Returns content and total_lines for "
                + "polling support. Content is capped (default 102400 bytes, override with max_bytes).",
            inputSchema, ToolSchema.Hints.READ_ONLY);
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

    @JsonProperty("max_bytes")
    @JsonPropertyDescription("Max size of the returned content in bytes (default 102400)")
    private Integer max_bytes;

    @Override
    public ToolResult run() {
        log.trace("tail_file: path={}, lines={}, after_line={}, pattern={}", path, lines, after_line, pattern);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        int numLines = lines != null ? lines : 50;
        int afterLine = after_line != null ? after_line : -1;
        int maxBytes = (max_bytes != null && max_bytes > 0) ? max_bytes : DEFAULT_MAX_BYTES;

        try {
            Path realPath = registry.resolve(path);

            if (!Files.exists(realPath)) {
                return ToolResult.error("File not found: " + path);
            }
            if (Files.isDirectory(realPath)) {
                return ToolResult.error("Path is a directory: " + path);
            }

            // Stream the file once with a bounded ring buffer: O(kept-lines) memory, never the
            // whole file. Tail mode keeps the last numLines; poll mode keeps lines after afterLine
            // up to RESULT_LINE_CAP. total_lines stays exact so polling keeps working.
            int capacity = afterLine >= 0 ? RESULT_LINE_CAP : numLines;
            ArrayDeque<String> buffer = new ArrayDeque<>();
            int totalLines = 0;
            try (BufferedReader r = Files.newBufferedReader(realPath)) {
                String line;
                while ((line = r.readLine()) != null) {
                    totalLines++; // this line's 1-based number
                    boolean keep = afterLine < 0 || totalLines > afterLine;
                    if (keep) {
                        if (line.length() > MAX_LINE_LEN) {
                            line = line.substring(0, MAX_LINE_LEN) + "...";
                        }
                        buffer.addLast(line);
                        if (buffer.size() > capacity) {
                            buffer.removeFirst();
                        }
                    }
                }
            }
            List<String> resultLines = new ArrayList<>(buffer);

            // Apply pattern filter if specified
            int matchedLines = resultLines.size();
            if (pattern != null && !pattern.isEmpty()) {
                Pattern regex = Pattern.compile(pattern);
                resultLines = resultLines.stream()
                    .filter(line -> regex.matcher(line).find())
                    .toList();
                matchedLines = resultLines.size();
            }

            // Enforce the total result-size cap, keeping the most recent (tail) bytes.
            String content = String.join("\n", resultLines);
            boolean truncated = false;
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            if (bytes.length > maxBytes) {
                truncated = true;
                // Keep the last maxBytes bytes, then drop the leading (possibly partial) line.
                String window = new String(bytes, bytes.length - maxBytes, maxBytes, StandardCharsets.UTF_8);
                int nl = window.indexOf('\n');
                content = nl >= 0 ? window.substring(nl + 1) : window;
            }

            // Build JSON response
            ObjectNode result = JSON.createObjectNode();
            result.put("content", content);
            result.put("total_lines", totalLines);
            if (pattern != null) {
                result.put("matched_lines", matchedLines);
            }
            if (truncated) {
                result.put("truncated", true);
            }

            log.trace("tail_file: returned {} lines, total={}, truncated={}", resultLines.size(), totalLines, truncated);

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
