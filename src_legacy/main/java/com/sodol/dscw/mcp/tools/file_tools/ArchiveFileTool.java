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

import java.awt.Desktop;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * Archive (move to recycle bin) a file or directory.
 *
 * Uses the system recycle bin so items can be recovered if needed.
 * Only works on systems that support Desktop.moveToTrash().
 */
public class ArchiveFileTool extends McpTool implements FileWriteTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private List<String> affectedPaths;

    @Override
    public String getToolName() { return "archive_file"; }

    @Override
    public List<String> getAffectedPaths() { return affectedPaths; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Path to file or directory to archive (move to recycle bin)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("archive_file",
            "Move a file or directory to the recycle bin. Can be restored from there if needed.",
            inputSchema);
    }

    private final SandboxRegistry registry;

    public ArchiveFileTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Path to file or directory to archive (move to recycle bin)")
    private String path;

    @Override
    public ToolResult run() {
        log.trace("archive_file: path={}", path);

        if (registry == null) {
            return ToolResult.error("No sandbox registry configured.");
        }
        if (path == null || path.isEmpty()) {
            return ToolResult.error("Path is required");
        }

        try {
            Path realPath = registry.resolve(path);

            if (!Files.exists(realPath)) {
                return ToolResult.error("Path not found: " + path);
            }

            if (!Desktop.isDesktopSupported()) {
                return ToolResult.error("Desktop operations not supported on this system");
            }

            Desktop desktop = Desktop.getDesktop();
            if (!desktop.isSupported(Desktop.Action.MOVE_TO_TRASH)) {
                return ToolResult.error("Move to trash not supported on this system");
            }

            if (desktop.moveToTrash(realPath.toFile())) {
                this.affectedPaths = List.of(path);
                notifyExecuted();
                return ToolResult.success("Moved to recycle bin: " + path);
            } else {
                return ToolResult.error("Failed to move to recycle bin: " + path);
            }

        } catch (SandboxViolationException e) {
            return ToolResult.error(e.getMessage());
        } catch (Exception e) {
            return ToolResult.error(e.getMessage());
        }
    }
}
