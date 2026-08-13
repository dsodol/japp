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
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Search file contents for a regex pattern.
 */
public class GrepTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int DEFAULT_MAX_BYTES = 10 * 1024;        // 10 KB cap on total result
    private static final int MAX_CONTENT_LEN = 300;               // per-match line truncation
    private static final long MAX_FILE_BYTES = 5L * 1024 * 1024;  // skip larger files during dir walk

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

        ObjectNode maxBytesProp = props.putObject("max_bytes");
        maxBytesProp.put("type", "integer");
        maxBytesProp.put("description", "Max total size of the result in bytes (default 10240). "
            + "Matches stop accumulating past this and a truncation note is appended. "
            + "Files over 5 MB are skipped during directory walks.");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("pattern").add("path");

        return new ToolSchema("grep",
            "Search file contents for a regex pattern. Result is capped (default 10240 bytes, "
                + "override with max_bytes); a truncation note is appended when the cap is hit.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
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

    @JsonProperty("max_bytes")
    @JsonPropertyDescription("Max total size of the result in bytes (default 10240)")
    private Integer max_bytes;

    @Override
    public ToolResult run() {
        log.trace("grep: pattern={}, path={}", pattern, path);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        int maxBytes = (max_bytes != null && max_bytes > 0) ? max_bytes : DEFAULT_MAX_BYTES;

        try {
            Pattern regex = Pattern.compile(pattern);
            Path realPath = registry.resolve(path);

            if (!Files.exists(realPath)) {
                return ToolResult.error("Path not found: " + path);
            }

            ArrayNode results = JSON.createArrayNode();
            int[] sizeAcc = {0};
            boolean[] truncated = {false};

            if (Files.isDirectory(realPath)) {
                List<Path> files;
                try (Stream<Path> paths = Files.walk(realPath)) {
                    files = paths.filter(Files::isRegularFile).toList();
                }
                for (Path file : files) {
                    if (truncated[0]) break;
                    try {
                        if (Files.size(file) > MAX_FILE_BYTES) continue; // don't crawl giant files in a tree walk
                    } catch (IOException e) {
                        continue;
                    }
                    grepFile(file, regex, results, maxBytes, sizeAcc, truncated);
                }
            } else {
                // Explicit single-file grep: always scanned (no size skip), still result-capped.
                grepFile(realPath, regex, results, maxBytes, sizeAcc, truncated);
            }

            if (truncated[0]) {
                int shown = results.size();
                ObjectNode note = JSON.createObjectNode();
                note.put("truncated", true);
                note.put("note", "Result truncated at ~" + maxBytes + " bytes (" + shown
                    + " matches shown). Narrow the pattern/path or raise max_bytes.");
                results.add(note);
            }

            log.trace("grep: {} matches, truncated={}", results.size(), truncated[0]);

            notifyExecuted();
            return ToolResult.success(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(results));

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("grep error: {}", e.getMessage(), e);
            return ToolResult.error("Grep error: " + e.getMessage());
        }
    }

    private void grepFile(Path file, Pattern pattern, ArrayNode results,
                          int maxBytes, int[] sizeAcc, boolean[] truncated) {
        // Stream line-by-line so a single large file never loads wholly into memory.
        try (java.io.BufferedReader r = Files.newBufferedReader(file)) {
            String line;
            int lineNum = 0;
            while ((line = r.readLine()) != null) {
                lineNum++;
                if (pattern.matcher(line).find()) {
                    String content = line.trim();
                    if (content.length() > MAX_CONTENT_LEN) {
                        content = content.substring(0, MAX_CONTENT_LEN) + "...";
                    }
                    ObjectNode match = JSON.createObjectNode();
                    match.put("file", file.toString().replace("\\", "/"));
                    match.put("line", lineNum);
                    match.put("content", content);

                    int matchSize = match.toString().length();
                    if (sizeAcc[0] + matchSize > maxBytes) {
                        truncated[0] = true;
                        return;
                    }
                    results.add(match);
                    sizeAcc[0] += matchSize;
                }
            }
        } catch (Exception e) {
            // Skip files we can't read (IO error, binary/charset mismatch, etc.)
        }
    }
}
