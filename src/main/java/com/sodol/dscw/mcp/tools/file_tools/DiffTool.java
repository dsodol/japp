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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Stateless unified diff of two files on disk. Both paths resolve through the sandbox
 * registry, so cross-root comparisons work. Text files only; binary and directories
 * fail fast.
 */
public class DiffTool extends McpTool implements FileReadTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_DIFF_FILE_BYTES = 10 * 1024 * 1024;
    private static final int DEFAULT_CONTEXT = 3;

    @Override
    public String getToolName() { return "diff"; }

    @Override
    public List<String> getAffectedPaths() {
        if (path_a == null) {
            return List.of();
        }
        return path_b == null ? List.of(path_a) : List.of(path_a, path_b);
    }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode aProp = props.putObject("path_a");
        aProp.put("type", "string");
        aProp.put("description", "First file (diff 'from' side)");

        ObjectNode bProp = props.putObject("path_b");
        bProp.put("type", "string");
        bProp.put("description", "Second file (diff 'to' side)");

        ObjectNode ctxProp = props.putObject("context");
        ctxProp.put("type", "integer");
        ctxProp.put("description", "Equal lines shown around each change (default 3)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path_a").add("path_b");

        return new ToolSchema("diff",
            "Unified line diff of two text files on disk (stateless; for changes since "
                + "the last read use delta). Works across sandbox roots. Identical files "
                + "are reported explicitly.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    private final SandboxRegistry registry;

    public DiffTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(value = "path_a", required = true)
    @JsonPropertyDescription("First file (diff 'from' side)")
    private String path_a;

    @JsonProperty(value = "path_b", required = true)
    @JsonPropertyDescription("Second file (diff 'to' side)")
    private String path_b;

    @JsonProperty("context")
    @JsonPropertyDescription("Equal lines shown around each change (default 3)")
    private Integer context;

    @Override
    public ToolResult run() {
        log.trace("diff: path_a={}, path_b={}, context={}", path_a, path_b, context);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        try {
            Path realA = registry.resolve(path_a);
            Path realB = registry.resolve(path_b);

            String problem = validate(realA, path_a);
            if (problem == null) {
                problem = validate(realB, path_b);
            }
            if (problem != null) {
                return ToolResult.error(problem);
            }

            byte[] bytesA = Files.readAllBytes(realA);
            byte[] bytesB = Files.readAllBytes(realB);
            if (UnifiedDiff.looksBinary(bytesA)) {
                return ToolResult.error("Binary file, diff not supported: " + path_a);
            }
            if (UnifiedDiff.looksBinary(bytesB)) {
                return ToolResult.error("Binary file, diff not supported: " + path_b);
            }

            String diff = UnifiedDiff.diff(path_a, path_b,
                new String(bytesA, StandardCharsets.UTF_8),
                new String(bytesB, StandardCharsets.UTF_8),
                context != null ? context : DEFAULT_CONTEXT);

            notifyExecuted();
            if (diff == null) {
                return ToolResult.success("Files are identical: " + path_a + " and " + path_b);
            }
            return ToolResult.success(diff);

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("diff error: {}", e.getMessage(), e);
            return ToolResult.error("Diff error: " + e.getMessage());
        }
    }

    /** Null when the path is a readable text-file candidate, else the error message. */
    private static String validate(Path real, String shown) throws Exception {
        if (!Files.exists(real)) {
            return "File not found: " + shown;
        }
        if (Files.isDirectory(real)) {
            return "Path is a directory: " + shown;
        }
        if (Files.size(real) > MAX_DIFF_FILE_BYTES) {
            return "File too large to diff (over " + MAX_DIFF_FILE_BYTES + " bytes): " + shown;
        }
        return null;
    }
}
