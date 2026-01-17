package com.sodol.dscw.mcp.tools.env_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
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
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Run a Java source file directly without compilation.
 */
public class RunJavaSourceTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public String getToolName() { return "runJavaUtilityClassWithoutCompilation"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode sourceFileProp = props.putObject("source_file");
        sourceFileProp.put("type", "string");
        sourceFileProp.put("description", "Path to the .java file to run");

        ObjectNode argsProp = props.putObject("args");
        argsProp.put("type", "string");
        argsProp.put("description", "Arguments to pass to the program");

        ObjectNode blockingProp = props.putObject("blocking");
        blockingProp.put("type", "boolean");
        blockingProp.put("description", "Wait for completion and return output (default: false)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("source_file");

        return new ToolSchema("runJavaUtilityClassWithoutCompilation",
            "Runs a Java source file directly without compilation, using Java's single-file execution feature. " +
            "Designed for utility classes only — CLI tools, test scripts, one-off utilities. " +
            "Default location: src/main/java/com/sodol/dscw/cli_util_apps/. " +
            "External libraries from lib/ are available on the classpath. " +
            "IMPORTANT: After starting, ALWAYS check logs for successful startup. " +
            "Logs location: logs/<full.class.Name>/<ClassName>_running_<PID>.log. " +
            "To terminate: use kill_process with the returned PID.",
            inputSchema);
    }

    private final SandboxRegistryRealPaths registry;

    public RunJavaSourceTool(SandboxRegistryRealPaths registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty(required = true)
    @JsonPropertyDescription("Path to the .java file to run")
    private String source_file;

    @JsonProperty
    @JsonPropertyDescription("Arguments to pass to the program")
    private String args;

    @JsonProperty
    @JsonPropertyDescription("Wait for completion and return output (default: false)")
    private Boolean blocking;

    @Override
    public ToolResult run() {
        boolean isBlocking = blocking != null && blocking;

        log.trace("runJavaSource: source_file={}, args={}, blocking={}", source_file, args, isBlocking);

        try {
            Path workingDir = registry.getCurrentDirectory();
            Path sourcePath = workingDir.resolve(source_file);

            if (!Files.exists(sourcePath)) {
                return ToolResult.error("Source file not found: " + source_file);
            }

            // Build classpath from lib/*.jar
            Path libDir = workingDir.resolve("lib");
            String classpath = libDir.toString() + "/*";

            // Build the java command
            List<String> javaCmd = new ArrayList<>();
            javaCmd.add("java");
            javaCmd.add("-cp");
            javaCmd.add(classpath);
            javaCmd.add(sourcePath.toString());

            // Add program arguments if provided
            if (args != null && !args.isBlank()) {
                for (String arg : args.trim().split("\\s+")) {
                    javaCmd.add(arg);
                }
            }

            // Build command to open in console window
            List<String> command = new ArrayList<>();
            command.add("cmd");
            command.add("/c");
            String title = sourcePath.getFileName().toString().replace(".java", "");
            StringBuilder startCmd = new StringBuilder("start \"" + title + "\" ");
            for (String part : javaCmd) {
                if (part.contains(" ")) {
                    startCmd.append("\"").append(part).append("\" ");
                } else {
                    startCmd.append(part).append(" ");
                }
            }
            command.add(startCmd.toString().trim());

            log.debug("runJavaSource command: {}", command);

            if (isBlocking) {
                ProcessBuilder pb = new ProcessBuilder(command);
                Process process = pb.start();
                int exitCode = process.waitFor();

                ObjectNode result = JSON.createObjectNode();
                result.put("exitCode", exitCode);
                result.put("output", "(output was displayed in console window)");
                notifyExecuted();
                return ToolResult.success(JSON.writeValueAsString(result));
            } else {
                ProcessBuilder pb = new ProcessBuilder(command);
                Process process = pb.start();
                long pid = process.pid();

                log.info("Started Java utility with PID: {}", pid);

                ObjectNode result = JSON.createObjectNode();
                result.put("pid", pid);
                notifyExecuted();
                return ToolResult.success(JSON.writeValueAsString(result));
            }

        } catch (Exception e) {
            log.error("runJavaSource error: {}", e.getMessage(), e);
            return ToolResult.error("runJavaSource error: " + e.getMessage());
        }
    }
}
