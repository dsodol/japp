package com.sodol.dscw.mcp.tools.env_tools;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.infra.SandboxViolationException;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.ToolResult;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.infra.SandboxRegistryRealPaths;
import com.sodol.infra.windows.Shell32;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Compiles a project. Supports multiple build systems: ds_build (direct javac),
 * Ant (build.xml), and Gradle (build.gradle). Auto-detects by default.
 */
public class CompileTool extends McpTool implements EnvTool {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    // Path patterns (relative to workingDir)
    private static final String VERSION_FILE_REL = "src/main/java/com/sodol/infra/buildnumber/BuildVersion.java";
    private static final String BUILD_NUMBER_FILE_REL = "src/main/java/com/sodol/infra/buildnumber/BuildNumber.java";
    private static final Pattern VALUE_PATTERN = Pattern.compile("VALUE\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern COUNTER_PATTERN = Pattern.compile("__(\\d{3})$");

    @Override
    public String getToolName() { return "compile"; }

    public static ToolSchema schema() {
        ObjectNode props = JSON.createObjectNode();

        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Project root path (required for remote connections, e.g. /ds_claude_workstation)");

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

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);

        return new ToolSchema("compile",
            "Compiles the project. Supports multiple build systems via 'mode' parameter: " +
            "auto (default, detects gradle/ant/ds_build), ds_build (javac pipeline with build number), " +
            "ant (Apache Ant), gradle (Gradle). " +
            "Optional 'task' parameter specifies ant target or gradle task.",
            inputSchema);
    }

    private final SandboxRegistryRealPaths registry;

    @JsonProperty
    private String path;

    @JsonProperty
    private String mode;

    @JsonProperty
    private String task;

    public CompileTool(SandboxRegistryRealPaths registry, Consumer<McpTool> onExecuted) {
        super(onExecuted);
        this.registry = registry;
    }

    @Override
    public ToolResult run() {
        log.trace("compile: starting");

        try {
            Path workingDir = resolveWorkingDir();

            String effectiveMode = resolveMode(workingDir);
            if (effectiveMode == null) {
                return ToolResult.error("Invalid mode: '" + mode + "'. Valid values: auto, ds_build, ant, gradle");
            }

            // Validate task+mode combination
            if (task != null && !task.isEmpty() && "ds_build".equals(effectiveMode)) {
                return ToolResult.error("task parameter is not supported for ds_build mode");
            }

            log.info("Build mode: {}", effectiveMode);

            return switch (effectiveMode) {
                case "ds_build" -> runDsBuild(workingDir);
                case "ant"      -> runAntBuild(workingDir);
                case "gradle"   -> runGradleBuild(workingDir);
                default         -> ToolResult.error("Unknown resolved mode: " + effectiveMode);
            };

        } catch (Exception e) {
            log.error("Compile error: {}", e.getMessage(), e);
            return ToolResult.error("Compile error: " + e.getMessage());
        }
    }

    private Path resolveWorkingDir() throws IOException {
        if (path != null && !path.isEmpty()) {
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
        return registry.getCurrentDirectory();
    }

    private String resolveMode(Path workingDir) {
        String m = (mode == null || mode.isEmpty()) ? "auto" : mode.trim().toLowerCase();
        return switch (m) {
            case "ds_build", "ant", "gradle" -> m;
            case "auto" -> detectBuildSystem(workingDir);
            default -> null;
        };
    }

    private String detectBuildSystem(Path workingDir) {
        if (Files.exists(workingDir.resolve("build.gradle")) ||
            Files.exists(workingDir.resolve("build.gradle.kts"))) {
            log.info("Auto-detected gradle (found build.gradle)");
            return "gradle";
        }
        if (Files.exists(workingDir.resolve("build.xml"))) {
            log.info("Auto-detected ant (found build.xml)");
            return "ant";
        }
        log.info("Auto-detected ds_build (fallback)");
        return "ds_build";
    }

    // ── ds_build mode ──────────────────────────────────────────────────

    private ToolResult runDsBuild(Path workingDir) {
        StringBuilder output = new StringBuilder();

        try {
            // Step 0: Clean out/ directory first
            log.info("Cleaning out/ directory...");
            output.append("=== Cleaning out/ ===\n");
            ToolResult cleanResult = clean(workingDir);
            output.append(cleanResult.text()).append("\n");

            // Step 1: Update build number
            log.info("Updating build number...");
            output.append("=== Updating build number ===\n");

            String buildNumber = updateBuildNumber(workingDir);
            output.append("Build number: ").append(buildNumber).append("\n");

            // Step 2: Create out/ if missing
            Path outDir = workingDir.resolve("out");
            if (!Files.exists(outDir)) {
                Files.createDirectories(outDir);
                log.debug("Created output directory: {}", outDir);
                output.append("Created output directory: ").append(outDir).append("\n");
            }

            // Step 3: Build classpath from lib/*.jar
            Path libDir = workingDir.resolve("lib");
            List<String> jars = new ArrayList<>();
            if (Files.exists(libDir)) {
                try (Stream<Path> paths = Files.walk(libDir)) {
                    jars = paths
                        .filter(p -> p.toString().endsWith(".jar"))
                        .map(Path::toString)
                        .collect(Collectors.toList());
                }
            }
            String classpath = String.join(File.pathSeparator, jars);
            log.debug("Found {} JAR files", jars.size());
            output.append("Found ").append(jars.size()).append(" JAR files\n");

            // Step 4: Find all source files
            Path srcDir = workingDir.resolve("src/main/java");
            List<String> sourceFiles = new ArrayList<>();
            if (Files.exists(srcDir)) {
                try (Stream<Path> paths = Files.walk(srcDir)) {
                    sourceFiles = paths
                        .filter(p -> p.toString().endsWith(".java"))
                        .map(Path::toString)
                        .collect(Collectors.toList());
                }
            }

            if (sourceFiles.isEmpty()) {
                log.warn("No source files found");
                return ToolResult.error("No source files found in " + srcDir);
            }

            log.info("Compiling {} source files...", sourceFiles.size());
            output.append("\n=== Compiling ").append(sourceFiles.size()).append(" source files ===\n");

            // Step 5: Run javac
            List<String> javacArgs = new ArrayList<>();
            javacArgs.add("javac");
            javacArgs.add("-d");
            javacArgs.add(outDir.toString());
            javacArgs.add("-cp");
            javacArgs.add(classpath);
            javacArgs.add("-encoding");
            javacArgs.add("UTF-8");
            javacArgs.add("--release");
            javacArgs.add("25");
            javacArgs.add("-Xlint:deprecation");
            javacArgs.add("-g");

            // Write sources to argfile (in data_runtime/, not out/ which gets cleaned)
            Path argFile = workingDir.resolve("data_runtime/sources.txt");
            Files.createDirectories(argFile.getParent());
            Files.writeString(argFile, String.join("\n", sourceFiles));
            log.debug("Wrote {} source files to {}", sourceFiles.size(), argFile);

            // Use argfile syntax
            javacArgs.add("@" + argFile.toString());

            ProcessResult compileResult = runProcess(javacArgs.toArray(new String[0]));
            output.append(compileResult.output());

            if (compileResult.exitCode() != 0) {
                log.error("Compilation failed with exit code {}", compileResult.exitCode());
                return ToolResult.error("Compilation failed:\n" + output);
            }

            log.info("Compilation successful");
            output.append("\nCompilation successful!");
            notifyExecuted();
            return ToolResult.success(output.toString());

        } catch (Exception e) {
            log.error("ds_build error: {}", e.getMessage(), e);
            return ToolResult.error("ds_build error: " + e.getMessage() + "\n" + output);
        }
    }

    private ToolResult clean(Path workingDir) {
        try {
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
            return ToolResult.success("Deleted out/ directory");

        } catch (Exception e) {
            log.error("Clean error: {}", e.getMessage(), e);
            return ToolResult.error("Clean error: " + e.getMessage());
        }
    }

    private String updateBuildNumber(Path workingDir) throws IOException {
        log.trace("updateBuildNumber: starting");

        Path versionFile = workingDir.resolve(VERSION_FILE_REL);
        Path buildNumberFile = workingDir.resolve(BUILD_NUMBER_FILE_REL);

        // 1. Read version from BuildVersion.java
        String version = extractValue(versionFile);
        if (version == null) {
            throw new IOException("Could not read version from " + versionFile);
        }
        log.debug("Version: {}", version);

        // 2. Read counter from BuildNumber.java (or 0 if missing)
        int counter = 0;
        if (Files.exists(buildNumberFile)) {
            String buildNumber = extractValue(buildNumberFile);
            if (buildNumber != null) {
                Matcher m = COUNTER_PATTERN.matcher(buildNumber);
                if (m.find()) {
                    counter = Integer.parseInt(m.group(1));
                }
            }
        }

        // 3. Increment counter
        counter++;

        // 4. Generate timestamp
        String timestamp = LocalDateTime.now().format(
            DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm"));

        // 5. Generate build number
        String buildNumber = String.format("%s__%s__%03d", version, timestamp, counter);

        // 6. Write BuildNumber.java
        String source = """
            package com.sodol.infra.buildnumber;

            /** Generated by CompileTool - DO NOT EDIT */
            public class BuildNumber {
                public static final String VALUE = "%s";
            }
            """.formatted(buildNumber);
        Files.writeString(buildNumberFile, source);

        log.trace("updateBuildNumber: result={}", buildNumber);
        return buildNumber;
    }

    private String extractValue(Path file) throws IOException {
        log.trace("extractValue: file={}", file);
        String content = Files.readString(file);
        Matcher m = VALUE_PATTERN.matcher(content);
        if (m.find()) {
            return m.group(1);
        }
        return null;
    }

    private record ProcessResult(int exitCode, String output) {}

    private ProcessResult runProcess(String... command) throws Exception {
        log.trace("runProcess: command={}", String.join(" ", command));

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);

        Process process = pb.start();

        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append("\n");
            }
        }

        int exitCode = process.waitFor();

        log.trace("runProcess: exitCode={}", exitCode);
        log.trace("runProcess: output={}", output);

        return new ProcessResult(exitCode, output.toString());
    }

    // ── ant mode ────────────────────────────────────────────────────

    private ToolResult runAntBuild(Path workingDir) {
        log.info("Running Ant build...");
        StringBuilder output = new StringBuilder();
        output.append("=== Running Ant build ===\n");

        try {
            if (!Files.exists(workingDir.resolve("build.xml"))) {
                return ToolResult.error("No build.xml found in " + workingDir);
            }

            Path logDir = workingDir.resolve("logs");
            Files.createDirectories(logDir);
            Path logFile = logDir.resolve("ant_build.log");

            List<String> command = new ArrayList<>();
            command.add("cmd");
            command.add("/c");
            command.add("ant");
            command.add("-logfile");
            command.add(logFile.toString());
            if (task != null && !task.isEmpty()) {
                command.add(task);
            }

            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(workingDir.toFile());
            pb.redirectErrorStream(true);

            Process process = pb.start();

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }

            int exitCode = process.waitFor();

            String logContent = Files.readString(logFile);
            output.append(logContent);

            if (exitCode != 0) {
                log.error("Ant build failed with exit code {}", exitCode);
                return ToolResult.error("Ant build failed (log: " + logFile + "):\n" + output);
            }

            log.info("Ant build successful");
            notifyExecuted();
            return ToolResult.success("Ant build successful (log: " + logFile + ")\n" + output);

        } catch (Exception e) {
            log.error("Ant build error: {}", e.getMessage(), e);
            return ToolResult.error("Ant build error: " + e.getMessage());
        }
    }

    // ── gradle mode ────────────────────────────────────────────────

    private ToolResult runGradleBuild(Path workingDir) {
        log.info("Running Gradle build...");
        StringBuilder output = new StringBuilder();
        output.append("=== Running Gradle build ===\n");

        try {
            boolean hasBuildFile = Files.exists(workingDir.resolve("build.gradle")) ||
                                   Files.exists(workingDir.resolve("build.gradle.kts"));
            if (!hasBuildFile) {
                return ToolResult.error("No build.gradle or build.gradle.kts found in " + workingDir);
            }

            Path logDir = workingDir.resolve("logs");
            Files.createDirectories(logDir);
            Path logFile = logDir.resolve("gradle_build.log");

            // Prefer wrapper if present
            String gradleCmd;
            if (Files.exists(workingDir.resolve("gradlew.bat"))) {
                gradleCmd = workingDir.resolve("gradlew.bat").toString();
            } else {
                gradleCmd = "gradle";
            }

            String effectiveTask = (task != null && !task.isEmpty()) ? task : "build";

            List<String> command = new ArrayList<>();
            command.add("cmd");
            command.add("/c");
            command.add(gradleCmd);
            command.add(effectiveTask);

            ProcessBuilder pb = new ProcessBuilder(command);
            pb.directory(workingDir.toFile());
            pb.redirectErrorStream(true);

            Process process = pb.start();

            StringBuilder processOutput = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    processOutput.append(line).append("\n");
                }
            }

            int exitCode = process.waitFor();

            Files.writeString(logFile, processOutput.toString());
            output.append(processOutput);

            if (exitCode != 0) {
                log.error("Gradle build failed with exit code {}", exitCode);
                return ToolResult.error("Gradle build failed (log: " + logFile + "):\n" + output);
            }

            log.info("Gradle build successful");
            notifyExecuted();
            return ToolResult.success("Gradle build successful (log: " + logFile + ")\n" + output);

        } catch (Exception e) {
            log.error("Gradle build error: {}", e.getMessage(), e);
            return ToolResult.error("Gradle build error: " + e.getMessage());
        }
    }
}
