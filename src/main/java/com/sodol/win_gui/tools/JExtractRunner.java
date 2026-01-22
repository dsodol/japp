package com.sodol.win_gui.tools;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sodol.infra.AppLogger;

import ch.qos.logback.classic.Level;

/**
 * CLI utility to run jextract and generate FFM bindings for Windows API.
 *
 * Generates complete bindings from Windows SDK headers into com.sodol.win_gui.ffm package.
 */
public class JExtractRunner {

    protected static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");
    protected static final Path JEXTRACT = Path.of("C:\\Misc\\jextract-25\\bin\\jextract.bat");
    protected static final Path WORK_DIR = WORKING_DIR.resolve("data_runtime/jextract_work");
    protected static final Path OUTPUT_DIR = WORKING_DIR.resolve("src/main/java");
    protected static final Path COMPILED_CLASSES_DIR = WORKING_DIR.resolve("out");
    protected static final Path JAR_OUTPUT = WORKING_DIR.resolve("lib/win_gui_ffm.jar");

    protected static final String TARGET_PACKAGE = "com.sodol.win_gui.ffm";
    protected static final String FFM_PACKAGE_PATH = "com/sodol/win_gui/ffm";
    protected static final int MIN_EXPECTED_CLASSES = 1000;  // jextract generates thousands of classes

    // Windows SDK paths - adjust version as needed
    protected static final Path WIN_SDK_UM = Path.of("C:\\Program Files (x86)\\Windows Kits\\10\\Include\\10.0.22621.0\\um");
    protected static final Path WIN_SDK_SHARED = Path.of("C:\\Program Files (x86)\\Windows Kits\\10\\Include\\10.0.22621.0\\shared");
    protected static final Path WIN_SDK_UCRT = Path.of("C:\\Program Files (x86)\\Windows Kits\\10\\Include\\10.0.22621.0\\ucrt");

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, JExtractRunner.class, Level.DEBUG);

        log.info("JExtractRunner started");
        log.info("Args: {}", String.join(" ", args));

        JExtractRunner runner = new JExtractRunner();
        runner.executeJextract(args);
    }

    /**
     * Execute jextract based on command line args.
     * Call this method when ready to actually run jextract.
     */
    protected void executeJextract(String[] args) throws Exception {
        log.info("JExtract Runner starting");
        log.info("jextract: {}", JEXTRACT);
        log.info("jextract exists: {}", Files.exists(JEXTRACT));
        log.info("Work dir: {}", WORK_DIR);
        log.info("Output dir: {}", OUTPUT_DIR);
        log.info("Target package: {}", TARGET_PACKAGE);
        log.info("WIN_SDK_UM: {}", WIN_SDK_UM);
        log.info("WIN_SDK_UM exists: {}", Files.isDirectory(WIN_SDK_UM));

        // Verify paths exist
        if (!Files.exists(JEXTRACT)) {
            log.error("jextract not found: {}", JEXTRACT);
            return;
        }

        if (!Files.isDirectory(WIN_SDK_UM)) {
            log.error("Windows SDK 'um' directory not found: {}", WIN_SDK_UM);
            log.info("Available SDK versions can be found in: C:\\Program Files (x86)\\Windows Kits\\10\\Include\\");
            return;
        }

        // Create work directory
        Files.createDirectories(WORK_DIR);

        // Determine what to generate based on args
        String target = args.length > 0 ? args[0] : "help";

        switch (target.toLowerCase()) {
            case "help" -> showJextractHelp();
            case "generate" -> generateWindowsH();
            case "generate-comdlg32" -> generateComdlg32();
            case "buildjar" -> buildJar();
            case "updatejar" -> updateJar(args);
            default -> {
                log.info("Usage: JExtractRunner [command]");
                log.info("");
                log.info("Commands:");
                log.info("  help              - Show jextract help");
                log.info("  generate          - Generate FFM bindings from Windows.h (main package)");
                log.info("  generate-comdlg32 - Generate FFM bindings for comdlg32.dll (sub-package)");
                log.info("  buildjar          - Build JAR from compiled FFM classes (initial build)");
                log.info("  updatejar <pkg>   - Add compiled sub-package to existing JAR");
                log.info("");
                log.info("Workflow for adding a new DLL:");
                log.info("  1. JExtractRunner generate-comdlg32  (generates to src/main/java)");
                log.info("  2. Compile project");
                log.info("  3. JExtractRunner updatejar comdlg32 (adds to existing JAR)");
                log.info("  4. Move sources to src_ref/win_gui_ffm_comdlg32/");
            }
        }

        log.info("Done");
    }

    protected void showJextractHelp() throws Exception {
        log.info("=== Showing jextract help ===");
        List<String> cmd = new ArrayList<>();
        cmd.add(JEXTRACT.toString());
        cmd.add("--help");
        runJextract(cmd);
    }

    protected void generateWindowsH() throws Exception {
        log.info("=== Generating complete Windows.h bindings (this may take a while) ===");

        List<String> cmd = buildBaseCommand("windows_h");
        // Windows.h links to multiple libraries
        cmd.add("-l"); cmd.add("user32");
        cmd.add("-l"); cmd.add("kernel32");
        cmd.add("-l"); cmd.add("gdi32");
        cmd.add(WIN_SDK_UM.resolve("Windows.h").toString());

        runJextract(cmd);
    }

    /**
     * Generate FFM bindings for comdlg32.dll (Common Dialogs).
     * Generates to sub-package: com.sodol.win_gui.ffm.comdlg32
     *
     * commdlg.h depends on Windows types, so we must include Windows.h first.
     * We create a wrapper header that includes both.
     */
    protected void generateComdlg32() throws Exception {
        log.info("=== Generating comdlg32 bindings (Common Dialogs) ===");

        // Create wrapper header that includes Windows.h first (commdlg.h needs Windows types)
        Path wrapperHeader = WORK_DIR.resolve("comdlg32_wrapper.h");
        String wrapperContent = """
            #define WIN32_LEAN_AND_MEAN
            #include <Windows.h>
            #include <commdlg.h>
            """;
        Files.writeString(wrapperHeader, wrapperContent);
        log.info("Created wrapper header: {}", wrapperHeader);

        List<String> cmd = new ArrayList<>();
        cmd.add(JEXTRACT.toString());

        // Output directory
        cmd.add("--output");
        cmd.add(OUTPUT_DIR.toString());

        // Target SUB-PACKAGE for comdlg32
        cmd.add("-t");
        cmd.add(TARGET_PACKAGE + ".comdlg32");

        // Include paths for Windows SDK
        cmd.add("-I");
        cmd.add(WIN_SDK_UM.toString());
        cmd.add("-I");
        cmd.add(WIN_SDK_SHARED.toString());
        cmd.add("-I");
        cmd.add(WIN_SDK_UCRT.toString());

        // Define Windows version macros
        cmd.add("-D");
        cmd.add("_WIN64");
        cmd.add("-D");
        cmd.add("_AMD64_");

        // Link comdlg32.dll
        cmd.add("-l");
        cmd.add("comdlg32");

        // Use wrapper header
        cmd.add(wrapperHeader.toString());

        runJextract(cmd);

        log.info("comdlg32 bindings generated to: {}", TARGET_PACKAGE + ".comdlg32");
        log.info("Next steps:");
        log.info("  1. Compile project");
        log.info("  2. JExtractRunner updatejar comdlg32");
    }

    /**
     * Update existing JAR with a new sub-package.
     * Uses 'jar uf' to add without touching existing contents.
     */
    protected void updateJar(String[] args) throws Exception {
        if (args.length < 2) {
            log.error("Usage: JExtractRunner updatejar <subpackage>");
            log.error("Example: JExtractRunner updatejar comdlg32");
            return;
        }

        String subPackage = args[1];
        String subPackagePath = FFM_PACKAGE_PATH + "/" + subPackage;
        Path compiledSubPackage = COMPILED_CLASSES_DIR.resolve(subPackagePath);

        log.info("=== Updating JAR with sub-package: {} ===", subPackage);

        // Verify JAR exists
        if (!Files.exists(JAR_OUTPUT)) {
            log.error("JAR does not exist: {}", JAR_OUTPUT);
            log.error("Run 'buildjar' first to create the main JAR.");
            return;
        }

        // Verify compiled sub-package exists
        if (!Files.isDirectory(compiledSubPackage)) {
            log.error("Compiled sub-package not found: {}", compiledSubPackage);
            log.error("Run 'compile' first.");
            return;
        }

        // Count classes in sub-package
        long classCount = countClassFiles(compiledSubPackage);
        log.info("Found {} class files in sub-package", classCount);

        if (classCount == 0) {
            log.error("No class files found. Nothing to add.");
            return;
        }

        // Update JAR using 'jar uf'
        log.info("Updating JAR: {}", JAR_OUTPUT);

        List<String> cmd = new ArrayList<>();
        cmd.add("jar");
        cmd.add("uf");  // Update existing JAR
        cmd.add(JAR_OUTPUT.toString());
        cmd.add("-C");
        cmd.add(COMPILED_CLASSES_DIR.toString());
        cmd.add(subPackagePath);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);

        Process process = pb.start();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.info("[jar] {}", line);
            }
        }

        int exitCode = process.waitFor();

        if (exitCode != 0) {
            log.error("jar update failed with exit code: {}", exitCode);
            return;
        }

        log.info("JAR updated successfully");
        log.info("Added {} classes from {}", classCount, subPackagePath);

        // Verify updated JAR
        verifyJar();

        log.info("Next step: move sources to src_ref/win_gui_ffm_{}/", subPackage);
    }

    protected List<String> buildBaseCommand(String headerName) {
        List<String> cmd = new ArrayList<>();
        cmd.add(JEXTRACT.toString());

        // Output directory
        cmd.add("--output");
        cmd.add(OUTPUT_DIR.toString());

        // Target package
        cmd.add("-t");
        cmd.add(TARGET_PACKAGE);

        // Include paths for Windows SDK
        cmd.add("-I");
        cmd.add(WIN_SDK_UM.toString());
        cmd.add("-I");
        cmd.add(WIN_SDK_SHARED.toString());
        cmd.add("-I");
        cmd.add(WIN_SDK_UCRT.toString());

        // Define Windows version macros
        cmd.add("-D");
        cmd.add("_WIN64");
        cmd.add("-D");
        cmd.add("_AMD64_");  // Target architecture
        cmd.add("-D");
        cmd.add("WIN32_LEAN_AND_MEAN");  // Exclude rarely-used stuff

        return cmd;
    }

    protected void runJextract(List<String> command) throws Exception {
        log.info("Running: {}", String.join(" ", command));

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(WORK_DIR.toFile());
        pb.redirectErrorStream(true);

        Process process = pb.start();

        // Stream output to log
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.info("[jextract] {}", line);
            }
        }

        int exitCode = process.waitFor();

        if (exitCode == 0) {
            log.info("jextract completed successfully");
        } else {
            log.error("jextract failed with exit code: {}", exitCode);
        }
    }

    /**
     * Build JAR from compiled FFM classes and verify contents.
     */
    protected void buildJar() throws Exception {
        log.info("=== Building FFM JAR ===");

        Path ffmClassesDir = COMPILED_CLASSES_DIR.resolve(FFM_PACKAGE_PATH);

        // Verify compiled classes exist
        if (!Files.isDirectory(ffmClassesDir)) {
            log.error("Compiled FFM classes not found at: {}", ffmClassesDir);
            log.error("Run 'compile' first to compile the project.");
            return;
        }

        // Count class files before building
        long classCount = countClassFiles(ffmClassesDir);
        log.info("Found {} class files in {}", classCount, ffmClassesDir);

        if (classCount < MIN_EXPECTED_CLASSES) {
            log.error("Expected at least {} classes, found only {}. Something is wrong.", MIN_EXPECTED_CLASSES, classCount);
            return;
        }

        // Build the JAR using jar command
        log.info("Creating JAR: {}", JAR_OUTPUT);

        List<String> cmd = new ArrayList<>();
        cmd.add("jar");
        cmd.add("cf");
        cmd.add(JAR_OUTPUT.toString());
        cmd.add("-C");
        cmd.add(COMPILED_CLASSES_DIR.toString());
        cmd.add(FFM_PACKAGE_PATH);

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);

        Process process = pb.start();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.info("[jar] {}", line);
            }
        }

        int exitCode = process.waitFor();

        if (exitCode != 0) {
            log.error("jar command failed with exit code: {}", exitCode);
            return;
        }

        // Verify JAR was created
        if (!Files.exists(JAR_OUTPUT)) {
            log.error("JAR file was not created: {}", JAR_OUTPUT);
            return;
        }

        long jarSize = Files.size(JAR_OUTPUT);
        log.info("JAR created: {} ({} bytes)", JAR_OUTPUT, jarSize);

        // Verify JAR contents
        verifyJar();
    }

    /**
     * Count .class files recursively in a directory.
     */
    protected long countClassFiles(Path dir) throws Exception {
        return Files.walk(dir)
            .filter(p -> p.toString().endsWith(".class"))
            .count();
    }

    /**
     * Verify JAR contents match expected class count.
     */
    protected void verifyJar() throws Exception {
        log.info("=== Verifying JAR contents ===");

        int classCount = 0;
        int totalEntries = 0;

        try (JarFile jarFile = new JarFile(JAR_OUTPUT.toFile())) {
            Enumeration<JarEntry> entries = jarFile.entries();

            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                totalEntries++;

                if (entry.getName().endsWith(".class")) {
                    classCount++;
                }
            }
        }

        log.info("JAR contains {} entries, {} class files", totalEntries, classCount);

        if (classCount < MIN_EXPECTED_CLASSES) {
            log.error("VERIFICATION FAILED: Expected at least {} classes, found only {}", MIN_EXPECTED_CLASSES, classCount);
            log.error("The JAR is incomplete. Do not use it.");
        } else {
            log.info("VERIFICATION PASSED: JAR contains {} classes (minimum expected: {})", classCount, MIN_EXPECTED_CLASSES);
            log.info("JAR is ready for use: {}", JAR_OUTPUT);
        }
    }
}
