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
 * Write content to a file. Creates parent directories if needed.
 */
public class WriteFileTool extends McpTool implements FileWriteTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "write_file"; }

    @Override
    public List<String> getAffectedPaths() { return path != null ? List.of(path) : List.of(); }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "File path to write");

        ObjectNode contentProp = props.putObject("content");
        contentProp.put("type", "string");
        contentProp.put("description", "Content to write");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path").add("content");

        return new ToolSchema("write_file",
            "Write content to a file. Creates or overwrites.",
            inputSchema, new ToolSchema.Hints(false, true, true, false));
    }

    private final SandboxRegistry registry;
    private final FileSnapshotStore snapshots;

    public WriteFileTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        this(registry, null, onExecuted);
    }

    /** snapshots may be null; when set, a successful write refreshes the delta baseline of tracked files. */
    public WriteFileTool(SandboxRegistry registry, FileSnapshotStore snapshots, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
        this.snapshots = snapshots;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("File path to write")
    private String path;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Content to write")
    private String content;

    @Override
    public ToolResult run() {
        log.trace("write_file: path={}, content_length={}", path, content != null ? content.length() : 0);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }

        try {
            Path realPath = registry.resolve(path);

            if (com.sodol.japp.core.GlobalsSharedBetweenSubapps.isFileProtected(realPath)) {
                return ToolResult.error("File is protected by the editor (read-only/user mode): " + path);
            }

            // Create parent directories if needed
            if (realPath.getParent() != null) {
                Files.createDirectories(realPath.getParent());
            }

            Files.writeString(realPath, content);
            log.trace("write_file: written {} bytes", content.length());

            if (snapshots != null) {
                snapshots.refreshIfTracked(realPath.toString(), content.getBytes(StandardCharsets.UTF_8));
            }

            notifyExecuted();
            return ToolResult.success("Written " + content.length() + " bytes to " + path);

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("write_file error: {}", e.getMessage(), e);
            return ToolResult.error("Write error: " + e.getMessage());
        }
    }
}
