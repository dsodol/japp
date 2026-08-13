package com.sodol.dscw.mcp.tools.env_tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistryRealPaths;
import com.sodol.infra.windows.Shell32;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Delete all compiled classes from out/ directory.
 */
public class CleanTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "clean"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        return new ToolSchema("clean",
            "Deletes all compiled classes from out/ directory.",
            inputSchema, new ToolSchema.Hints(false, true, true, false));
    }

    private final SandboxRegistryRealPaths registry;

    public CleanTool(SandboxRegistryRealPaths registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @Override
    public ToolResult run() {
        log.trace("clean: starting");

        try {
            Path workingDir = registry.getCurrentDirectory();
            Path outDir = workingDir.resolve("out");

            if (!Files.exists(outDir)) {
                log.info("out/ directory does not exist, nothing to clean");
                return ToolResult.success("out/ directory does not exist, nothing to clean");
            }

            log.info("Cleaning out/ directory...");

            int result = Shell32.DeleteDirectory(outDir);
            if (result != 0) {
                log.error("SHFileOperation failed with error code: {}", result);
                return ToolResult.error("Failed to delete out/: error code " + result);
            }

            log.info("Deleted out/ directory");
            notifyExecuted();
            return ToolResult.success("Deleted out/ directory");

        } catch (Exception e) {
            log.error("Clean error: {}", e.getMessage(), e);
            return ToolResult.error("Clean error: " + e.getMessage());
        }
    }
}
