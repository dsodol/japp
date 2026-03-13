import ch.qos.logback.classic.Level;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;

// Collections
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Time
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

// Logback
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.ConsoleAppender;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.core.rolling.FixedWindowRollingPolicy;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.SizeBasedTriggeringPolicy;
import ch.qos.logback.core.util.FileSize;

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
public class BuildStableCLI {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static final Path WORKING_DIR = Path.of("").toAbsolutePath();
    public static final Path APPS_JSON = WORKING_DIR.resolve("data/apps.json");
    public static final Path OUT_DIR = WORKING_DIR.resolve("out");
    public static final Path STABLE_DIR = WORKING_DIR.resolve("stable");
    public static final Path LIB_DIR = WORKING_DIR.resolve("lib");
    public static final Path DATA_DIR = WORKING_DIR.resolve("data");

    public static void main(String[] args) {
        AppLogger.initializeWithConsole(WORKING_DIR, BuildStableCLI.class, Level.INFO);

        if (args.length < 1) {
            log.error("Usage: stable.cmd <app_name>");
            log.error("App name can be apps.json key (ds_base_app) or simple class name (DSBaseApp)");
            System.exit(1);
        }

        try {
            AppInfo appInfo = readAppInfo(args[0]);
            buildStable(appInfo);
            log.info("Stable build complete!");
            System.exit(0);
        } catch (Exception e) {
            log.error("Stable build failed: {}", e.getMessage(), e);
            System.exit(1);
        }
    }

    /**
     * Build a stable version for the given app. Creates JAR, copies exe, generates ini in stable/.
     */
    public static void buildStable(AppInfo appInfo) throws Exception {
        log.info("Building stable version for: {}", appInfo.exeName);
        log.info("Main class: {}", appInfo.mainClass);

        if (!Files.exists(OUT_DIR)) {
            throw new RuntimeException("out/ directory does not exist. Run build.cmd first.");
        }

        Files.createDirectories(STABLE_DIR);

        // Package out/ into JAR
        Path jarPath = STABLE_DIR.resolve(appInfo.mainClass + ".jar");
        createJar(OUT_DIR, jarPath, appInfo.mainClass);
        log.info("Created JAR: {}", jarPath);

        // Copy exe
        Path srcExe = WORKING_DIR.resolve(appInfo.exeName + ".exe");
        Path destExe = STABLE_DIR.resolve(appInfo.exeName + ".exe");
        if (!Files.exists(srcExe)) {
            throw new RuntimeException("Exe not found: " + srcExe + ". Run launcher_build/build.cmd first.");
        }
        Files.copy(srcExe, destExe, StandardCopyOption.REPLACE_EXISTING);
        log.info("Copied exe: {}", destExe);

        // Generate ini
        Path iniPath = STABLE_DIR.resolve(appInfo.exeName + ".ini");
        String libPath = LIB_DIR.toAbsolutePath().toString();
        String jarAbsPath = jarPath.toAbsolutePath().toString();
        String iniContent = generateIni(appInfo.mainClass, libPath, jarAbsPath, WORKING_DIR.toString(), "");
        Files.writeString(iniPath, iniContent);
        log.info("Generated ini: {}", iniPath);
    }

    public static AppInfo readAppInfo(String appName) throws Exception {
        if (!Files.exists(APPS_JSON)) {
            throw new RuntimeException("apps.json not found: " + APPS_JSON);
        }

        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(Files.readString(APPS_JSON));

        // Try exact key match first
        String matchedKey = appName;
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
                    matchedKey = entry.getKey();
                    log.info("Matched by simple class name: {} -> {}", appName, matchedKey);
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

        String exeName = mainClass.substring(mainClass.lastIndexOf('.') + 1);

        return new AppInfo(matchedKey, mainClass, exeName);
    }

    /**
     * Read all apps from apps.json.
     */
    public static List<AppInfo> readAllAppInfos() throws Exception {
        if (!Files.exists(APPS_JSON)) {
            throw new RuntimeException("apps.json not found: " + APPS_JSON);
        }

        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(Files.readString(APPS_JSON));

        List<AppInfo> apps = new ArrayList<>();
        var fields = root.fields();
        while (fields.hasNext()) {
            var entry = fields.next();
            JsonNode node = entry.getValue();
            String mainClass = node.has("mainClass") ? node.get("mainClass").asText() : null;
            if (mainClass != null && !mainClass.isEmpty()) {
                String exeName = mainClass.substring(mainClass.lastIndexOf('.') + 1);
                apps.add(new AppInfo(entry.getKey(), mainClass, exeName));
            }
        }
        return apps;
    }

    public static void createJar(Path sourceDir, Path jarPath, String mainClass) throws Exception {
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

    /**
     * Generate ini file content.
     * @param mainClass fully qualified main class name
     * @param libPath absolute path to lib directory
     * @param jarAbsPath absolute path to the app JAR
     * @param wdPath working directory path for --wd
     * @param extraArgs additional args appended after --wd (e.g. "--no-debug-api"), empty string if none
     */
    public static String generateIni(String mainClass, String libPath, String jarAbsPath, String wdPath, String extraArgs) {
        String jdkPath = detectJdkPath();

        String args = String.format(
                "--enable-native-access=ALL-UNNAMED -cp \"%s\\*;%s\" %s --wd \"%s\"",
                libPath, jarAbsPath, mainClass, wdPath
        );

        if (extraArgs != null && !extraArgs.isEmpty()) {
            args += " " + extraArgs;
        }

        return "jdk=" + jdkPath + "\nargs=" + args;
    }

    public static String detectJdkPath() {
        // Find java.exe in PATH and return its parent's parent (jdk root)
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return "";

        for (String dir : pathEnv.split(";")) {
            Path javaExe = Path.of(dir, "java.exe");
            if (Files.exists(javaExe)) {
                // java.exe is in <jdk>/bin, so parent's parent is jdk root
                Path jdkRoot = javaExe.getParent().getParent();
                return jdkRoot.toAbsolutePath().toString();
            }
        }
        return "";
    }

    public record AppInfo(String key, String mainClass, String exeName) {}


    /**
     * Configures Logback for file and UI output.
     * File path: logs/<full.package.ClassName>/<ClassName>.log
     * Format: [yyyy-MM-dd HH:mm:ss.fff] [LEVEL] Message
     * Rotation: keeps 3 files
     */
    public static class AppLogger {

        /**
         * Log detail level - controls how much location info appears in log lines.
         */
        public enum LogDetailLevel {
            LINE,   // [class.method:line] - most detailed
            METHOD, // [class.method] - no line numbers
            CLASS   // [class] - just the class name
        }

        /**
         * Logging mode - controls how log levels are applied.
         */
        public enum LoggingMode {
            APP,   // Single log level for entire app
            CLASS  // Per-class log levels
        }

        private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

        private static Path workingDirectory;
        private static final Map<String, Level> classLogLevels = new ConcurrentHashMap<>();
        private static boolean initialized = false;
        private static Path currentLogFile;
        private static String simpleClassName;

        // Log pattern - matches guide spec
        private static final String LOG_PATTERN_LINE = "[%date{yyyy-MM-dd HH:mm:ss.SSS}] [%level] [%class.%method:%line] %msg%n";
        private static final String LOG_PATTERN_METHOD = "[%date{yyyy-MM-dd HH:mm:ss.SSS}] [%level] [%class.%method] %msg%n";
        private static final String LOG_PATTERN_CLASS = "[%date{yyyy-MM-dd HH:mm:ss.SSS}] [%level] [%class] %msg%n";

        private static String logPattern = LOG_PATTERN_LINE;

        // Timestamp format for log file names
        private static final DateTimeFormatter LOG_FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss");

        /**
         * Initialize basic logging with hardcoded defaults.
         */
        public static synchronized void initializeBasic(Path wd, Class<?> mainClass) {
            initialize(wd, mainClass, LogDetailLevel.LINE, null, null);
        }

        /**
         * Initialize the logging system with default detail level (LINE).
         */
        public static synchronized void initialize(Path wd, Class<?> mainClass) {
            initialize(wd, mainClass, LogDetailLevel.LINE, null, null);
        }

        /**
         * Initialize the logging system.
         */
        public static synchronized void initialize(Path wd, Class<?> mainClass, LogDetailLevel detailLevel) {
            initialize(wd, mainClass, detailLevel, null, null);
        }

        /**
         * Initialize the logging system with mode and level support.
         */
        public static synchronized void initialize(Path wd, Class<?> mainClass, LogDetailLevel detailLevel,
                                                   LoggingMode loggingMode, Level appLogLevel) {
            if (initialized) {
                return;
            }

            workingDirectory = wd;

            // Set log pattern based on detail level
            LogDetailLevel level = detailLevel != null ? detailLevel : LogDetailLevel.LINE;
            logPattern = switch (level) {
                case METHOD -> LOG_PATTERN_METHOD;
                case CLASS -> LOG_PATTERN_CLASS;
                case LINE -> LOG_PATTERN_LINE;
            };

            LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();

            // Create logs directory
            String fullClassName = mainClass.getName();
            simpleClassName = mainClass.getSimpleName();
            Path logDir = wd.resolve("logs").resolve(fullClassName);
            try {
                Files.createDirectories(logDir);
            } catch (IOException e) {
                fatal("Failed to create log directory: " + logDir, e);
            }

            // Rotate existing running log files to old
            rotateRunningLogs(logDir, simpleClassName);

            // Create new running log file with PID
            long pid = ProcessHandle.current().pid();
            String logFileName = simpleClassName + "_running_" + pid + ".log";
            currentLogFile = logDir.resolve(logFileName);

            // Cleanup old logs (keep only 3)
            cleanupOldLogs(logDir, simpleClassName, 3);

            // Create file appender with rotation
            RollingFileAppender<ILoggingEvent> fileAppender = createFileAppender(context, currentLogFile, logDir, simpleClassName);

            // Configure root logger
            ch.qos.logback.classic.Logger rootLogger = context.getLogger(ch.qos.logback.classic.Logger.ROOT_LOGGER_NAME);
            rootLogger.detachAndStopAllAppenders();
            rootLogger.addAppender(fileAppender);

            // Root logger at INFO silences third-party libraries
            rootLogger.setLevel(Level.INFO);

            // com.sodol.* gets the user's configured level
            Level sodolLevel = Level.TRACE;
            if (loggingMode != LoggingMode.CLASS && appLogLevel != null) {
                sodolLevel = appLogLevel;
            }
            ch.qos.logback.classic.Logger sodolLogger = context.getLogger("com.sodol");
            sodolLogger.setLevel(sodolLevel);

            initialized = true;
        }

        /**
         * Initialize logging with console output. Useful for CLI utility apps.
         */
        public static synchronized void initializeWithConsole(Path wd, Class<?> mainClass, Level level) {
            initialize(wd, mainClass, LogDetailLevel.LINE, null, level);

            // Add console appender
            LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
            ConsoleAppender<ILoggingEvent> console = new ConsoleAppender<>();
            console.setContext(context);
            PatternLayoutEncoder encoder = new PatternLayoutEncoder();
            encoder.setContext(context);
            encoder.setPattern("[%date{HH:mm:ss.SSS}] [%level] %msg%n");
            encoder.start();
            console.setEncoder(encoder);
            console.start();
            ch.qos.logback.classic.Logger rootLogger = context.getLogger(ch.qos.logback.classic.Logger.ROOT_LOGGER_NAME);
            rootLogger.addAppender(console);
        }

        /**
         * Rotate existing _running_ log files to _old_ with timestamp.
         */
        private static void rotateRunningLogs(Path logDir, String baseName) {
            String timestamp = LocalDateTime.now().format(LOG_FILE_TIMESTAMP);
            try (Stream<Path> files = Files.list(logDir)) {
                files.filter(p -> {
                            String name = p.getFileName().toString();
                            return name.startsWith(baseName + "_running_") && name.endsWith(".log");
                        })
                        .forEach(runningFile -> {
                            String name = runningFile.getFileName().toString();
                            String oldName = baseName + "_old_" + timestamp + ".log";
                            Path oldFile = runningFile.getParent().resolve(oldName);
                            int counter = 1;
                            while (Files.exists(oldFile)) {
                                oldName = baseName + "_old_" + timestamp + "_" + counter + ".log";
                                oldFile = runningFile.getParent().resolve(oldName);
                                counter++;
                            }
                            try {
                                Files.move(runningFile, oldFile);
                            } catch (IOException e) {
                                System.err.println("Could not rotate log (locked?): " + name + "; skipping.");
                            }
                        });
            } catch (IOException e) {
                System.err.println("Warning: Failed to list log directory: " + e.getMessage());
            }
        }

        /**
         * Clean up old log files, keeping only the specified count.
         */
        private static void cleanupOldLogs(Path logDir, String baseName, int keepCount) {
            try (Stream<Path> files = Files.list(logDir)) {
                List<Path> oldFiles = files
                        .filter(p -> {
                            String name = p.getFileName().toString();
                            return name.startsWith(baseName + "_old_") && name.endsWith(".log");
                        })
                        .sorted(Comparator.comparing(Path::getFileName).reversed())
                        .skip(keepCount)
                        .toList();

                for (Path file : oldFiles) {
                    try {
                        Files.delete(file);
                    } catch (IOException e) {
                        System.err.println("Warning: Could not delete old log: " + file.getFileName());
                    }
                }
            } catch (IOException e) {
                System.err.println("Warning: Failed to cleanup old logs: " + e.getMessage());
            }
        }

        /**
         * Create a rolling file appender.
         */
        private static RollingFileAppender<ILoggingEvent> createFileAppender(
                LoggerContext context, Path logFile, Path logDir, String simpleClassName) {

            RollingFileAppender<ILoggingEvent> appender = new RollingFileAppender<>();
            appender.setContext(context);
            appender.setFile(logFile.toString());
            appender.setAppend(true);

            // Rolling policy - fixed window
            FixedWindowRollingPolicy rollingPolicy = new FixedWindowRollingPolicy();
            rollingPolicy.setContext(context);
            rollingPolicy.setParent(appender);
            rollingPolicy.setFileNamePattern(logDir.resolve(simpleClassName + ".%i.log").toString());
            rollingPolicy.setMinIndex(1);
            rollingPolicy.setMaxIndex(3);
            rollingPolicy.start();

            // Triggering policy - size based (10MB)
            SizeBasedTriggeringPolicy<ILoggingEvent> triggeringPolicy = new SizeBasedTriggeringPolicy<>();
            triggeringPolicy.setContext(context);
            triggeringPolicy.setMaxFileSize(FileSize.valueOf("10MB"));
            triggeringPolicy.start();

            appender.setRollingPolicy(rollingPolicy);
            appender.setTriggeringPolicy(triggeringPolicy);

            // Encoder
            PatternLayoutEncoder encoder = new PatternLayoutEncoder();
            encoder.setContext(context);
            encoder.setPattern(logPattern);
            encoder.start();
            appender.setEncoder(encoder);

            appender.start();
            return appender;
        }

        /**
         * Add an appender to the root logger.
         */
        public static void addAppender(ch.qos.logback.core.Appender<ILoggingEvent> appender) {
            if (!initialized) {
                throw new IllegalStateException("Call initialize() first");
            }

            LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
            ch.qos.logback.classic.Logger rootLogger = context.getLogger(ch.qos.logback.classic.Logger.ROOT_LOGGER_NAME);
            rootLogger.addAppender(appender);
        }

        /**
         * Get the current log pattern.
         */
        public static String getLogPattern() {
            return logPattern;
        }

        /**
         * Set log level for a specific class.
         */
        public static void setClassLogLevel(String className, Level level) {
            classLogLevels.put(className, level);
            LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
            ch.qos.logback.classic.Logger logger = context.getLogger(className);
            logger.setLevel(level);
        }

        /**
         * Set app-wide log level.
         */
        public static void setAppLogLevel(Level level) {
            LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
            ch.qos.logback.classic.Logger sodolLogger = context.getLogger("com.sodol");
            sodolLogger.setLevel(level);
            log.debug("App log level set to {}", level);
        }

        /**
         * Stage 2: Reconfigure logging after SQLite is available.
         */
        public static synchronized void reconfigure(LogDetailLevel detailLevel, LoggingMode loggingMode, Level appLogLevel) {
            if (!initialized) {
                log.warn("reconfigure() called before initialize() - ignoring");
                return;
            }

            if (loggingMode != LoggingMode.CLASS && appLogLevel != null) {
                setAppLogLevel(appLogLevel);
            }
        }

        /**
         * Get log level for a specific class.
         */
        public static Level getClassLogLevel(String className) {
            return classLogLevels.getOrDefault(className, Level.TRACE);
        }

        /**
         * Get all configured class log levels.
         */
        public static Map<String, Level> getAllClassLogLevels() {
            return new ConcurrentHashMap<>(classLogLevels);
        }

        /**
         * Set multiple class log levels from a map.
         */
        public static void setClassLogLevels(Map<String, Level> levels) {
            int loaded = 0;
            for (Map.Entry<String, Level> entry : levels.entrySet()) {
                setClassLogLevel(entry.getKey(), entry.getValue());
                log.trace("Set log level {}: {}", entry.getKey(), entry.getValue());
                loaded++;
            }
            log.debug("Set {} per-class log levels", loaded);
        }

        /**
         * Fatal error handler.
         */
        private static void fatal(String message, Exception e) {
            System.err.println("FATAL: " + message);
            e.printStackTrace(System.err);
            throw new RuntimeException(message, e);
        }

        /**
         * Shutdown the logging system.
         */
        public static synchronized void shutdown() {
            if (!initialized || currentLogFile == null) {
                return;
            }

            log.info("Shutting down logging");

            LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
            ch.qos.logback.classic.Logger rootLogger = context.getLogger(ch.qos.logback.classic.Logger.ROOT_LOGGER_NAME);
            rootLogger.detachAndStopAllAppenders();

            if (Files.exists(currentLogFile)) {
                String name = currentLogFile.getFileName().toString();
                String baseName = name.substring(0, name.indexOf("_running_"));
                String timestamp = LocalDateTime.now().format(LOG_FILE_TIMESTAMP);
                String oldName = baseName + "_old_" + timestamp + ".log";
                Path oldFile = currentLogFile.getParent().resolve(oldName);
                try {
                    Files.move(currentLogFile, oldFile);
                } catch (IOException e) {
                    System.err.println("Warning: Could not rename log on shutdown: " + e.getMessage());
                }
            }

            initialized = false;
            currentLogFile = null;
        }
    }

}
