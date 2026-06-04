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

import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * Read file contents as exact bytes, with optional line offset/limit.
 *
 * By default the output is the raw file content (CRLF and trailing newline preserved),
 * so it can be used verbatim as the old_string for the {@code edit} tool. Set
 * line_numbers to prefix each line with its 1-based number for navigation; numbered
 * output is NOT byte-exact and must not be used to build an edit old_string.
 */
public class ReadFileTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int DEFAULT_MAX_BYTES = 100 * 1024; // 100 KB (~25K tokens)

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

        ObjectNode maxBytesProp = props.putObject("max_bytes");
        maxBytesProp.put("type", "integer");
        maxBytesProp.put("description", "Max bytes to read from the start of the file "
            + "(default 102400). Guards against loading huge files into memory; output "
            + "is truncated if exceeded.");

        ObjectNode lineNumbersProp = props.putObject("line_numbers");
        lineNumbersProp.put("type", "boolean");
        lineNumbersProp.put("description", "Prefix each line with its 1-based number "
            + "(for navigation only; numbered output is NOT byte-exact and must not be "
            + "used as an edit old_string). Default false.");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("read_file",
            "Read file contents as exact bytes (CRLF preserved). Optional offset and "
                + "limit (by line) for large files. Optional max_bytes caps how much is "
                + "read (default 102400). Optional line_numbers for navigation.",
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

    @JsonProperty("max_bytes")
    @JsonPropertyDescription("Max bytes to read from the start of the file (default 102400)")
    private Integer max_bytes;

    @JsonProperty("line_numbers")
    @JsonPropertyDescription("Prefix each line with its 1-based number (navigation only)")
    private Boolean line_numbers;

    @Override
    public ToolResult run() {
        boolean numbered = line_numbers != null && line_numbers;
        log.trace("read_file: path={}, offset={}, limit={}, max_bytes={}, line_numbers={}", path, offset, limit, max_bytes, numbered);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        try {
            Path realPath = registry.resolve(path);

            if (!Files.exists(realPath)) {
                return ToolResult.error("File not found: " + path);
            }
            if (Files.isDirectory(realPath)) {
                return ToolResult.error("Path is a directory: " + path);
            }

            int cap = (max_bytes != null && max_bytes > 0) ? max_bytes : DEFAULT_MAX_BYTES;
            byte[] raw;
            try (InputStream in = Files.newInputStream(realPath)) {
                raw = in.readNBytes(cap + 1);
            }
            boolean truncated = raw.length > cap;
            if (truncated) {
                raw = Arrays.copyOf(raw, cap);
            }
            String fileContent = new String(raw, StandardCharsets.UTF_8);

            boolean sliced = offset != null || limit != null;
            String content;
            if (!sliced && !numbered) {
                // Fast path: return raw bytes verbatim, the edit-matchable form.
                content = fileContent;
                log.trace("read_file: read {} bytes (raw)", fileContent.length());
            } else {
                // Split keeping each line's terminator attached, so CRLF survives slicing.
                // A trailing empty element (no final newline) is dropped to avoid a phantom line.
                String[] parts = fileContent.split("(?<=\n)", -1);
                int total = parts.length;
                if (total > 0 && parts[total - 1].isEmpty()) {
                    total--; // file ended with a newline; ignore the empty tail
                }

                int off = offset != null ? offset : 0;
                int lim = limit != null ? limit : Integer.MAX_VALUE;
                int start = Math.min(Math.max(off, 0), total);
                int end = (lim == Integer.MAX_VALUE) ? total : Math.min(start + lim, total);

                StringBuilder sb = new StringBuilder();
                for (int i = start; i < end; i++) {
                    if (numbered) {
                        sb.append(i + 1).append('\t');
                    }
                    sb.append(parts[i]);
                }
                content = sb.toString();
                log.trace("read_file: read {} lines [{}, {}) of {}, numbered={}", end - start, start, end, total, numbered);
            }

            if (truncated) {
                content = content + "\n\n[read_file: output truncated to " + cap
                    + " bytes; file is larger. Pass a bigger max_bytes to read more.]";
            }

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
