package com.sodol.dscw.mcp.tools.env_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.infra.SandboxRegistry;
import com.sodol.infra.SandboxViolationException;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Compile tool for virtual-path MCP servers (e.g. Redaktor).
 * Same build logic as CompileTool but accepts SandboxRegistry (interface)
 * and requires the path parameter (no current directory fallback).
 */
public class CompileToolVirtual extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "compile"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Project root path (required, e.g. /japp)");

        ObjectNode modeProp = props.putObject("mode");
        modeProp.put("type", "string");
        modeProp.put("description",
            "Build mode: auto, ds_build, ant, gradle. Default: auto. " +
            "auto detects build system (gradle > ant > ds_build). " +
            "ds_build uses direct javac with build number update. " +
            "ant runs Apache Ant via build.xml. " +
            "gradle runs Gradle via build.gradle/build.gradle.kts.");

        ObjectNode taskProp = props.putObject("task");
        taskProp.put("type", "string");
        taskProp.put("description",
            "Build task/target for ant or gradle (e.g. 'dist', 'compileJava'). " +
            "Ant default: default target from build.xml. Gradle default: build. " +
            "Not valid for ds_build mode.");

        {
            ObjectNode propsField = props.putObject("props");
            propsField.put("type", "object");
            propsField.put("description",
                "Ant -D properties (mode=ant only). Each key/value becomes -Dkey=value on the ant command line. " +
                "Example for invoking a 'run' target: {\"mainclass\": \"com.sodol.foo.Bar\", \"runargs\": \"--wd C:\\\\path\"}. " +
                "Note: <arg line=\"${runargs}\"/> in build.xml whitespace-tokenizes runargs, so paths with spaces still split. " +
                "Rejected for ds_build and gradle modes.");
            ObjectNode propsAdditional = propsField.putObject("additionalProperties");
            propsAdditional.put("type", "string");
        }

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        ArrayNode required = inputSchema.putArray("required");
        required.add("path");

        return new ToolSchema("compile",
            "Compiles the project. Supports multiple build systems via 'mode' parameter: " +
            "auto (default, detects gradle/ant/ds_build), ds_build (javac pipeline with build number), " +
            "ant (Apache Ant), gradle (Gradle). " +
            "Optional 'task' parameter specifies ant target or gradle task. " +
            "Optional 'props' parameter passes -D properties to ant (ant mode only).",
            inputSchema);
    }

    private final SandboxRegistry registry;

    @JsonProperty(required = true)
    private String path;

    @JsonProperty
    private String mode;

    @JsonProperty
    private String task;

    @JsonProperty
    private Map<String, String> props;

    public CompileToolVirtual(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @Override
    public ToolResult run() {
        log.trace("compile: starting");

        try {
            if (path == null || path.isEmpty()) {
                return ToolResult.error("path parameter is required");
            }

            Path workingDir = resolveWorkingDir();
            ToolResult result = new ProjectBuilder().build(workingDir, mode, task, props);
            if (result.success()) {
                notifyExecuted();
            }
            return result;

        } catch (Exception e) {
            log.error("Compile error: {}", e.getMessage(), e);
            return ToolResult.error("Compile error: " + e.getMessage());
        }
    }

    private Path resolveWorkingDir() throws IOException {
        try {
            Path workingDir = registry.resolve(path);
            if (!Files.isDirectory(workingDir)) {
                throw new IOException("Path is not a directory: " + path);
            }
            log.debug("Using provided path: {}", workingDir);
            return workingDir;
        } catch (SandboxViolationException e) {
            throw new IOException("Path not allowed: " + path + ". Must be under allowed roots.");
        }
    }
}
