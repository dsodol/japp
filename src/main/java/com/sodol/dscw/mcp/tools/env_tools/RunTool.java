package com.sodol.dscw.mcp.tools.env_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Run an application using its custom launcher.
 */
public class RunTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String DEBUG_SETTINGS_FILE_REL = "data/debug_settings.json";
    private static final String APPS_FILE_REL = "data/apps.json";
    private static final String DEFAULT_APP = "ds_base_app";
    private static final int DEFAULT_DEBUG_PORT = 5005;

    @Override
    public String getToolName() { return "run"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", EnvToolPaths.PATH_DESCRIPTION);

        ObjectNode appProp = props.putObject("app");
        appProp.put("type", "string");
        appProp.put("description", "App name from apps.json (default: ds_base_app)");

        ObjectNode debugProp = props.putObject("debug");
        debugProp.put("type", "boolean");
        debugProp.put("description", "Enable JDWP debug agent (default: false)");

        ObjectNode suspendProp = props.putObject("suspend");
        suspendProp.put("type", "boolean");
        suspendProp.put("description", "Wait for debugger before starting, only when debug=true (default: false)");

        ObjectNode argsProp = props.putObject("args");
        argsProp.put("type", "string");
        argsProp.put("description", "Additional command line args (e.g., '--console', '-Xmx4g')");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        return new ToolSchema("run",
            "Runs an application using its custom launcher (<AppName>.exe). " +
            "The launcher reads default args from <AppName>.ini and appends any extra args. " +
            "Use 'args' for additional command line arguments (e.g., '--console' to see stdout/stderr, '-Xmx4g' for heap). " +
            "Use 'debug=true' to enable JDWP debugger. Use 'suspend=true' to wait for debugger before starting.",
            inputSchema, new ToolSchema.Hints(false, true, false, false));
    }

    private final SandboxRegistry registry;

    public RunTool(SandboxRegistry registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @JsonProperty
    @JsonPropertyDescription("Project root path")
    private String path;

    @JsonProperty
    @JsonPropertyDescription("App name from apps.json (default: ds_base_app)")
    private String app;

    @JsonProperty
    @JsonPropertyDescription("Enable JDWP debug agent (default: false)")
    private Boolean debug;

    @JsonProperty
    @JsonPropertyDescription("Wait for debugger before starting (default: false)")
    private Boolean suspend;

    @JsonProperty
    @JsonPropertyDescription("Additional command line args")
    private String args;

    @Override
    public ToolResult run() {
        String appName = app != null ? app : DEFAULT_APP;
        boolean enableDebug = debug != null && debug;
        boolean suspendOnStart = suspend != null && suspend;

        log.trace("run: app={}, debug={}, suspend={}, args={}", appName, enableDebug, suspendOnStart, args);

        try {
            Path workingDir = EnvToolPaths.projectDir(registry, path);

            String mainClass = readMainClass(workingDir, appName);
            if (mainClass == null) {
                return ToolResult.error("Unknown app: " + appName + ". Check data/apps.json");
            }

            // Derive exe name from mainClass (e.g., "com.sodol.dscw.DSBaseApp" -> "DSBaseApp.exe")
            String simpleClassName = mainClass.substring(mainClass.lastIndexOf('.') + 1);
            String exeName = simpleClassName + ".exe";
            Path exePath = workingDir.resolve(exeName);

            if (!Files.exists(exePath)) {
                return ToolResult.error(EnvToolPaths.forClient(registry, "Launcher not found: " + exePath +
                    "\nMake sure the app has been built with launcher_build/build.cmd"));
            }

            // Build command
            List<String> command = new ArrayList<>();
            command.add(exePath.toString());

            // Add debug agent if requested
            Integer debugPort = null;
            if (enableDebug) {
                int configuredPort = readDebugPort(workingDir);
                debugPort = findAvailablePort(configuredPort);
                if (debugPort != configuredPort) {
                    log.info("Port {} in use, using port {}", configuredPort, debugPort);
                }
                String jdwpAgent = String.format(
                    "-agentlib:jdwp=transport=dt_socket,server=y,suspend=%s,address=*:%d",
                    suspendOnStart ? "y" : "n",
                    debugPort
                );
                command.add(jdwpAgent);
            }

            // Add extra args if provided
            if (args != null && !args.isBlank()) {
                for (String arg : args.trim().split("\\s+")) {
                    command.add(arg);
                }
            }

            log.debug("run command: {}", command);

            ProcessBuilder pb = new ProcessBuilder(command);
            Process process = pb.start();
            long pid = process.pid();

            // Build result JSON
            ObjectNode result = JSON.createObjectNode();
            result.put("app", appName);
            result.put("pid", pid);
            result.put("exe", exeName);
            if (debugPort != null) {
                result.put("debug_port", debugPort);
                if (suspendOnStart) {
                    result.put("status", "waiting for debugger");
                }
            }

            log.info("Started {} with PID: {}{}", appName, pid,
                debugPort != null ? ", debug_port: " + debugPort : "");
            notifyExecuted();
            return ToolResult.success(JSON.writeValueAsString(result));

        } catch (Exception e) {
            log.error("Run error: {}", e.getMessage(), e);
            return ToolResult.error(EnvToolPaths.forClient(registry, "Run error: " + e.getMessage()));
        }
    }

    private String readMainClass(Path workingDir, String appName) throws IOException {
        log.trace("readMainClass: app={}", appName);
        Path appsFile = workingDir.resolve(APPS_FILE_REL);
        if (!Files.exists(appsFile)) {
            log.warn("Apps file not found: {}", appsFile);
            return null;
        }
        JsonNode root = JSON.readTree(appsFile.toFile());
        JsonNode appNode = root.get(appName);
        if (appNode == null) {
            log.warn("App not found in registry: {}", appName);
            return null;
        }
        JsonNode mainClassNode = appNode.get("mainClass");
        if (mainClassNode == null || !mainClassNode.isTextual()) {
            log.warn("mainClass not found for app: {}", appName);
            return null;
        }
        String mainClass = mainClassNode.asText();
        log.trace("readMainClass: mainClass={}", mainClass);
        return mainClass;
    }

    private int readDebugPort(Path workingDir) throws IOException {
        log.trace("readDebugPort: starting");
        Path debugSettingsFile = workingDir.resolve(DEBUG_SETTINGS_FILE_REL);
        if (Files.exists(debugSettingsFile)) {
            JsonNode root = JSON.readTree(debugSettingsFile.toFile());
            JsonNode portNode = root.get("javaDebugPort");
            if (portNode != null && portNode.isNumber()) {
                int port = portNode.asInt();
                log.trace("readDebugPort: port={}", port);
                return port;
            }
        }
        log.trace("readDebugPort: using default={}", DEFAULT_DEBUG_PORT);
        return DEFAULT_DEBUG_PORT;
    }

    private int findAvailablePort(int startPort) {
        int port = startPort;
        int maxAttempts = 100;

        for (int i = 0; i < maxAttempts; i++) {
            try (java.net.ServerSocket socket = new java.net.ServerSocket(port)) {
                socket.close();
                log.trace("findAvailablePort: port {} is available", port);
                return port;
            } catch (IOException e) {
                log.debug("Port {} in use, trying next", port);
                port++;
            }
        }
        throw new RuntimeException("No available port found after " + maxAttempts + " attempts starting from " + startPort);
    }
}
