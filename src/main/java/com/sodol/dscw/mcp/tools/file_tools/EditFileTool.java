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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Exact-string replacement in an existing file.
 *
 * Matching is line-ending insensitive: file content and old_string/new_string are
 * normalized to LF before matching, so an LF-only old_string matches a CRLF file. The
 * file's original line-ending convention is detected and re-applied on write, so a CRLF
 * file stays CRLF. old_string must match exactly once unless replace_all is set.
 */
public class EditFileTool extends McpTool implements FileWriteTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "edit"; }

    @Override
    public List<String> getAffectedPaths() { return path != null ? List.of(path) : List.of(); }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "File path to edit (must already exist)");

        ObjectNode oldProp = props.putObject("old_string");
        oldProp.put("type", "string");
        oldProp.put("description", "Exact text to replace. Must match the file bytes "
            + "exactly (use raw read_file output, NOT line-numbered output).");

        ObjectNode newProp = props.putObject("new_string");
        newProp.put("type", "string");
        newProp.put("description", "Replacement text. May be empty to delete old_string.");

        ObjectNode allProp = props.putObject("replace_all");
        allProp.put("type", "boolean");
        allProp.put("description", "Replace every occurrence instead of requiring a unique match (default false).");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path").add("old_string").add("new_string");

        return new ToolSchema("edit",
            "Exact string replacement in a file. old_string must match exactly once "
                + "unless replace_all is true.",
            inputSchema, new ToolSchema.Hints(false, false, false, false));
    }

    private final SandboxRegistry registry;
    private final FileSnapshotStore snapshots;

    public EditFileTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        this(registry, null, onExecuted);
    }

    /** snapshots may be null; when set, a successful edit refreshes the delta baseline of tracked files. */
    public EditFileTool(SandboxRegistry registry, FileSnapshotStore snapshots, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
        this.snapshots = snapshots;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("File path to edit (must already exist)")
    private String path;

    @JsonProperty(value = "old_string", required = true)
    @JsonPropertyDescription("Exact text to replace")
    private String old_string;

    @JsonProperty(value = "new_string", required = true)
    @JsonPropertyDescription("Replacement text (may be empty to delete)")
    private String new_string;

    @JsonProperty("replace_all")
    @JsonPropertyDescription("Replace every occurrence instead of requiring a unique match")
    private Boolean replace_all;

    @Override
    public ToolResult run() {
        boolean all = replace_all != null && replace_all;
        log.trace("edit: path={}, old_len={}, new_len={}, replace_all={}",
            path,
            old_string != null ? old_string.length() : 0,
            new_string != null ? new_string.length() : 0,
            all);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }
        if (old_string == null || old_string.isEmpty()) {
            return ToolResult.error("old_string is required and must be non-empty");
        }
        if (new_string == null) {
            return ToolResult.error("new_string is required (use empty string to delete)");
        }
        if (old_string.equals(new_string)) {
            return ToolResult.error("old_string and new_string are identical; nothing to do");
        }

        try {
            Path realPath = registry.resolve(path);

            if (com.sodol.japp.core.GlobalsSharedBetweenSubapps.isFileProtected(realPath)) {
                return ToolResult.error("File is protected by the editor (read-only/user mode): " + path);
            }

            if (!Files.exists(realPath)) {
                return ToolResult.error("File not found: " + path);
            }
            if (Files.isDirectory(realPath)) {
                return ToolResult.error("Path is a directory: " + path);
            }

            String rawContent = Files.readString(realPath);
            log.trace("edit: read {} bytes from {}", rawContent.length(), path);

            // Line-ending insensitive matching. Callers can only author LF breaks, so
            // normalize CRLF -> LF before matching; remember the file's convention and
            // re-apply it on write so a CRLF file stays CRLF.
            boolean crlf = rawContent.contains("\r\n");
            String content = rawContent.replace("\r\n", "\n");
            String oldNorm = old_string.replace("\r\n", "\n");
            String newNorm = new_string.replace("\r\n", "\n");

            int count = countOccurrences(content, oldNorm);
            if (count == 0) {
                return ToolResult.error("old_string not found in " + path);
            }
            if (!all && count > 1) {
                return ToolResult.error("old_string not unique (" + count + " occurrences) in "
                    + path + "; add more surrounding context or use replace_all");
            }

            String result;
            int replaced;
            if (all) {
                result = content.replace(oldNorm, newNorm);
                replaced = count;
            } else {
                int idx = content.indexOf(oldNorm);
                result = content.substring(0, idx) + newNorm + content.substring(idx + oldNorm.length());
                replaced = 1;
            }

            if (crlf) {
                result = result.replace("\n", "\r\n");
            }

            Files.writeString(realPath, result);
            log.trace("edit: wrote {} bytes to {}, {} replacement(s)", result.length(), path, replaced);

            if (snapshots != null) {
                snapshots.refreshIfTracked(realPath.toString(), result.getBytes(StandardCharsets.UTF_8));
            }

            notifyExecuted();
            return ToolResult.success("Edited " + path + " (" + replaced
                + (replaced == 1 ? " replacement)" : " replacements)"));

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("edit error: {}", e.getMessage(), e);
            return ToolResult.error("Edit error: " + e.getMessage());
        }
    }

    /** Count non-overlapping occurrences of needle in haystack. */
    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int from = 0;
        int idx;
        while ((idx = haystack.indexOf(needle, from)) >= 0) {
            count++;
            from = idx + needle.length();
        }
        return count;
    }
}
