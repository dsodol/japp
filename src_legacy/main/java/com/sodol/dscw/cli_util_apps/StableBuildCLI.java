package com.sodol.dscw.cli_util_apps;

import ch.qos.logback.classic.Level;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedOutputStream;
import java.io.FileOutputStream;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;

/**
 * Builds a stable version of an application.
 *
 * <p>A "stable" version freezes the current compiled classes into a JAR file,
 * allowing continued development in out/ without breaking the stable deployment.
 *
 * <h2>Usage</h2>
 * <pre>
 * java --enable-native-access=ALL-UNNAMED -cp "lib/*" src/.../StableBuildCLI.java &lt;app_name&gt;
 * </pre>
 *
 * <p>App name can be either:
 * <ul>
 *   <li>A key in data/apps.json (e.g., "ds_base_app", "headless_rider")</li>
 *   <li>A simple class name (e.g., "DSBaseApp", "HeadlessRiderApp")</li>
 * </ul>
 *
 * <h2>What It Does</h2>
 * <ol>
 *   <li>Reads apps.json to get mainClass for the given app name</li>
 *   <li>Creates stable/ directory if it doesn't exist</li>
 *   <li>Packages all classes from out/ into a JAR named {mainClass}.jar</li>
 *   <li>Copies the app's exe from project root to stable/</li>
 *   <li>Generates an ini file with absolute paths:
 *       <ul>
 *         <li>lib/* → project's lib/ directory</li>
 *         <li>JAR → stable/ directory</li>
 *         <li>--wd → project root</li>
 *       </ul>
 *   </li>
 * </ol>
 *
 * <h2>Output</h2>
 * <pre>
 * stable/
 *   ├── {ExeName}.exe      (copied from project root)
 *   ├── {ExeName}.ini      (generated, all absolute paths)
 *   └── {mainClass}.jar    (packaged from out/)
 * </pre>
 *
 * <h2>Example</h2>
 * <pre>
 * stable.cmd ds_base_app     (by apps.json key)
 * stable.cmd DSBaseApp       (by simple class name)
 *
 * Result:
 *   stable/DSBaseApp.exe
 *   stable/DSBaseApp.ini
 *   stable/com.sodol.dscw.DSBaseApp.jar
 * </pre>
 */
public class StableBuildCLI {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path WORKING_DIR = Path.of("").toAbsolutePath();
    private static final Path APPS_JSON = WORKING_DIR.resolve("data/apps.json");
    private static final Path OUT_DIR = WORKING_DIR.resolve("out");
    private static final Path STABLE_DIR = WORKING_DIR.resolve("stable");
    private static final Path LIB_DIR = WORKING_DIR.resolve("lib");

    public static void main(String[] args) {
        AppLogger.initializeWithConsole(WORKING_DIR, StableBuildCLI.class, Level.INFO);

        if (args.length < 1) {
            log.error("Usage: stable.cmd <app_name>");
            log.error("App name can be apps.json key (ds_base_app) or simple class name (DSBaseApp)");
            System.exit(1);
        }

        String appName = args[0];
        log.info("Building stable version for: {}", appName);

        try {
            // 1. Read apps.json and get app info
            AppInfo appInfo = readAppInfo(appName);
            log.info("Main class: {}", appInfo.mainClass);
            log.info("Exe name: {}", appInfo.exeName);

            // 2. Verify out/ exists
            if (!Files.exists(OUT_DIR)) {
                throw new RuntimeException("out/ directory does not exist. Run build.cmd first.");
            }

            // 3. Create stable/ dir
            Files.createDirectories(STABLE_DIR);
            log.info("Stable directory: {}", STABLE_DIR);

            // 4. Package out/ into JAR
            Path jarPath = STABLE_DIR.resolve(appInfo.mainClass + ".jar");
            createJar(OUT_DIR, jarPath, appInfo.mainClass);
            log.info("Created JAR: {}", jarPath);

            // 5. Copy exe
            Path srcExe = WORKING_DIR.resolve(appInfo.exeName + ".exe");
            Path destExe = STABLE_DIR.resolve(appInfo.exeName + ".exe");
            if (!Files.exists(srcExe)) {
                throw new RuntimeException("Exe not found: " + srcExe + ". Run launcher_build/build.cmd first.");
            }
            Files.copy(srcExe, destExe, StandardCopyOption.REPLACE_EXISTING);
            log.info("Copied exe: {}", destExe);

            // 6. Generate ini
            Path iniPath = STABLE_DIR.resolve(appInfo.exeName + ".ini");
            String iniContent = generateIni(appInfo.mainClass, jarPath);
            Files.writeString(iniPath, iniContent);
            log.info("Generated ini: {}", iniPath);

            log.info("Stable build complete!");
            System.exit(0);

        } catch (Exception e) {
            log.error("Stable build failed: {}", e.getMessage(), e);
            System.exit(1);
        }
    }

    private static AppInfo readAppInfo(String appName) throws Exception {
        if (!Files.exists(APPS_JSON)) {
            throw new RuntimeException("apps.json not found: " + APPS_JSON);
        }

        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(Files.readString(APPS_JSON));

        // Try exact key match first
        JsonNode appNode = root.get(appName);

        // If not found, search by simple class name
        if (appNode == null) {
            var fields = root.fields();
            while (fields.hasNext()) {
                var entry = fields.next();
                JsonNode node = entry.getValue();
                String mainClass = node.has("mainClass") ? node.get("mainClass").asText() : null;
                if (mainClass != null && mainClass.endsWith("." + appName)) {
                    appNode = node;
                    log.info("Matched by simple class name: {} -> {}", appName, entry.getKey());
                    break;
                }
            }
        }

        if (appNode == null) {
            throw new RuntimeException("App not found in apps.json: " + appName);
        }

        String mainClass = appNode.get("mainClass").asText();
        if (mainClass == null || mainClass.isEmpty()) {
            throw new RuntimeException("No mainClass defined for app: " + appName);
        }

        // Exe name is the simple class name (last part of mainClass)
        String exeName = mainClass.substring(mainClass.lastIndexOf('.') + 1);

        return new AppInfo(mainClass, exeName);
    }

    private static void createJar(Path sourceDir, Path jarPath, String mainClass) throws Exception {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
        manifest.getMainAttributes().putValue("Main-Class", mainClass);

        try (JarOutputStream jos = new JarOutputStream(
                new BufferedOutputStream(new FileOutputStream(jarPath.toFile())), manifest)) {

            try (Stream<Path> paths = Files.walk(sourceDir)) {
                paths.filter(Files::isRegularFile).forEach(file -> {
                    try {
                        String entryName = sourceDir.relativize(file).toString().replace('\\', '/');
                        JarEntry entry = new JarEntry(entryName);
                        entry.setTime(Files.getLastModifiedTime(file).toMillis());
                        jos.putNextEntry(entry);
                        Files.copy(file, jos);
                        jos.closeEntry();
                    } catch (Exception e) {
                        throw new RuntimeException("Failed to add file to JAR: " + file, e);
                    }
                });
            }
        }

        long fileCount;
        try (Stream<Path> paths = Files.walk(sourceDir)) {
            fileCount = paths.filter(Files::isRegularFile).count();
        }
        log.info("Packaged {} files into JAR", fileCount);
    }

    private static String generateIni(String mainClass, Path jarPath) {
        // Format: --enable-native-access=ALL-UNNAMED -cp "lib/*;jar" mainClass --wd "path"
        String libPath = LIB_DIR.toAbsolutePath().toString();
        String jarAbsPath = jarPath.toAbsolutePath().toString();
        String wdPath = WORKING_DIR.toString();

        return String.format(
                "--enable-native-access=ALL-UNNAMED -cp \"%s\\*;%s\" %s --wd \"%s\"",
                libPath, jarAbsPath, mainClass, wdPath
        );
    }

    private record AppInfo(String mainClass, String exeName) {}
}
