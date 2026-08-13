package com.sodol.dscw.mcp.tools.env_tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistryRealPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * List all registered apps from apps.json.
 */
public class ListAppsTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String APPS_FILE_REL = "data/apps.json";

    @Override
    public String getToolName() { return "list_apps"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        return new ToolSchema("list_apps",
            "Lists all registered apps from apps.json with their main classes and descriptions.",
            inputSchema, ToolSchema.Hints.READ_ONLY);
    }

    private final SandboxRegistryRealPaths registry;

    public ListAppsTool(SandboxRegistryRealPaths registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @Override
    public ToolResult run() {
        log.trace("list_apps: starting");

        try {
            Path workingDir = registry.getCurrentDirectory();
            Path appsFile = workingDir.resolve(APPS_FILE_REL);

            if (!Files.exists(appsFile)) {
                return ToolResult.error("Apps file not found: " + appsFile);
            }

            JsonNode root = JSON.readTree(appsFile.toFile());

            StringBuilder sb = new StringBuilder();
            sb.append("Registered apps:\n\n");

            root.fieldNames().forEachRemaining(appName -> {
                JsonNode app = root.get(appName);
                String mainClass = app.has("mainClass") ? app.get("mainClass").asText() : "(no mainClass)";
                String description = app.has("description") ? app.get("description").asText() : "";
                sb.append(String.format("  %s\n    mainClass: %s\n", appName, mainClass));
                if (!description.isEmpty()) {
                    sb.append(String.format("    description: %s\n", description));
                }
                sb.append("\n");
            });

            notifyExecuted();
            return ToolResult.success(sb.toString());

        } catch (Exception e) {
            log.error("list_apps error: {}", e.getMessage(), e);
            return ToolResult.error("list_apps error: " + e.getMessage());
        }
    }
}
