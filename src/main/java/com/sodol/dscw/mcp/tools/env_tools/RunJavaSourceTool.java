package com.sodol.dscw.mcp.tools.env_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Run a Java source file directly without compilation.
 * Default: background launch with stdout/stderr captured into {@link McpProcessRegistry}.
 * Option console=true: opens a console window instead (output not captured).
 */
public class RunJavaSourceTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Max chars of captured output returned in a blocking tool result. */
    private static final int BLOCKING_OUTPUT_CAP = 64 * 1024;

    @Override
    public String getToolName() { return "runJavaUtilityClassWithoutCompilation"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", EnvToolPaths.PATH_DESCRIPTION +
            ". A relative 'source_file' is resolved against it; lib/ is taken from it");

        ObjectNode sourceFileProp = props.putObject("source_file");
        sourceFileProp.put("type", "string");
        sourceFileProp.put("description", "Path to the .java file to run");

        ObjectNode argsProp = props.putObject("args");
        argsProp.put("type", "string");
        argsProp.put("description", "Arguments to pass to the program");

        ObjectNode blockingProp = props.putObject("blocking");
        blockingProp.put("type", "boolean");
        blockingProp.put("description", "Wait for completion and return output (default: false)");

        ObjectNode consoleProp = props.putObject("console");
        consoleProp.put("type", "boolean");
        consoleProp.put("description", "Open a console window for output instead of background capture (default: false)");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("source_file");

        return new ToolSchema("runJavaUtilityClassWithoutCompilation",
            "Runs a Java source file directly without compilation, using Java's single-file execution feature. " +
            "Designed for utility classes only — CLI tools, test scripts, one-off utilities. " +
            "Default location: src/main/java/com/sodol/dscw/cli_util_apps/. " +
            "External libraries from lib/ are available on the classpath. " +
            "By default the process runs in the background and stdout/stderr is captured; " +
            "blocking=true waits for completion and returns the captured output and exit code. " +
            "console=true opens a console window instead (output is not captured). " +
            "IMPORTANT: After starting, ALWAYS check logs for successful startup. " +
            "Logs location: logs/<full.class.Name>/<ClassName>_running_<PID>.log. " +
            "To terminate: use kill_process with the returned PID.",
            inputSchema, new ToolSchema.Hints(false, true, false, false));
    }

    private final SandboxRegistry registry;

    public RunJavaSourceTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty
    @JsonPropertyDescription("Project root path")
    private String path;

    @JsonProperty(required = true)
    @JsonPropertyDescription("Path to the .java file to run")
    private String source_file;

    @JsonProperty
    @JsonPropertyDescription("Arguments to pass to the program")
    private String args;

    @JsonProperty
    @JsonPropertyDescription("Wait for completion and return output (default: false)")
    private Boolean blocking;

    @JsonProperty
    @JsonPropertyDescription("Open a console window for output instead of background capture (default: false)")
    private Boolean console;

    @Override
    public ToolResult run() {
        boolean isBlocking = blocking != null && blocking;
        boolean useConsole = console != null && console;

        log.trace("runJavaSource: source_file={}, args={}, blocking={}, console={}", source_file, args, isBlocking, useConsole);

        try {
            Path workingDir = EnvToolPaths.projectDir(registry, path);
            Path sourcePath = EnvToolPaths.file(registry, workingDir, source_file);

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

            String title = sourcePath.getFileName().toString().replace(".java", "");

            McpProcessEntry entry = useConsole
                    ? startInConsole(javaCmd, title)
                    : startInBackground(javaCmd, title);
            McpProcessRegistry.add(entry);
            entry.getProcess().onExit().thenAccept(p -> entry.markExited(p.exitValue()));

            if (isBlocking) {
                int exitCode = entry.getProcess().waitFor();

                ObjectNode result = JSON.createObjectNode();
                result.put("exitCode", exitCode);
                result.put("output", useConsole
                        ? "(output was displayed in console window)"
                        : EnvToolPaths.forClient(registry, entry.getOutputTail(BLOCKING_OUTPUT_CAP)));
                notifyExecuted();
                return ToolResult.success(JSON.writeValueAsString(result));
            } else {
                ObjectNode result = JSON.createObjectNode();
                result.put("pid", entry.getPid());
                if (useConsole) {
                    result.put("note", "output in console window");
                }
                notifyExecuted();
                return ToolResult.success(JSON.writeValueAsString(result));
            }

        } catch (Exception e) {
            log.error("runJavaSource error: {}", e.getMessage(), e);
            return ToolResult.error(EnvToolPaths.forClient(registry, "runJavaSource error: " + e.getMessage()));
        }
    }

    private McpProcessEntry startInBackground(List<String> javaCmd, String title) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(javaCmd);
        pb.redirectErrorStream(true);
        Process process = pb.start();

        log.info("Started Java utility in background: pid={}, name={}", process.pid(), title);

        McpProcessEntry entry = new McpProcessEntry(process, getToolName(), title, source_file, args, false);

        Thread reader = new Thread(() -> drainOutput(process, entry), "mcp-proc-output-" + process.pid());
        reader.setDaemon(true);
        reader.start();

        return entry;
    }

    private void drainOutput(Process process, McpProcessEntry entry) {
        try (BufferedReader r = process.inputReader()) {
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) != -1) {
                entry.appendOutput(buf, n);
            }
        } catch (IOException e) {
            log.debug("Output drain ended for pid {}: {}", entry.getPid(), e.getMessage());
        }
    }

    private McpProcessEntry startInConsole(List<String> javaCmd, String title) throws IOException {
        List<String> command = new ArrayList<>();
        command.add("cmd");
        command.add("/c");
        // /WAIT keeps cmd alive while java runs: exit code propagates and the java child stays reachable for tree kill
        StringBuilder startCmd = new StringBuilder("start \"" + title + "\" /WAIT ");
        for (String part : javaCmd) {
            if (part.contains(" ")) {
                startCmd.append("\"").append(part).append("\" ");
            } else {
                startCmd.append(part).append(" ");
            }
        }
        command.add(startCmd.toString().trim());

        log.debug("runJavaSource console command: {}", command);

        Process process = new ProcessBuilder(command).start();

        log.info("Started Java utility in console: cmd pid={}, name={}", process.pid(), title);

        return new McpProcessEntry(process, getToolName(), title, source_file, args, true);
    }
}
