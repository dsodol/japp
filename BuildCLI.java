import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import ch.qos.logback.core.ConsoleAppender;
import ch.qos.logback.core.rolling.FixedWindowRollingPolicy;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.SizeBasedTriggeringPolicy;
import ch.qos.logback.core.util.FileSize;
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
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Minimal build CLI. Just run it — it builds.
 *
 * Usage: java --enable-native-access=ALL-UNNAMED -cp "lib/*" BuildCLI.java
 */
public class BuildCLI {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path WORKING_DIR = Path.of("").toAbsolutePath();
    private static final Path VERSION_FILE = WORKING_DIR.resolve("src/main/java/com/sodol/infra/buildnumber/BuildVersion.java");
    private static final Path BUILD_NUMBER_FILE = WORKING_DIR.resolve("src/main/java/com/sodol/infra/buildnumber/BuildNumber.java");

    private static final Pattern VALUE_PATTERN = Pattern.compile("VALUE\\s*=\\s*\"([^\"]+)\"");
    private static final Pattern COUNTER_PATTERN = Pattern.compile("__(\\d{3})$");

    public static void main(String[] args) {
        // Ensure required directories exist
        ensureDirectories();

        // Initialize logging
        AppLogger.initializeWithConsole(WORKING_DIR, BuildCLI.class, Level.INFO);

        log.info("Build starting...");

        try {
            // 1. Clean
            clean();

            // 2. Update build number
            String buildNumber = updateBuildNumber();
            log.info("Build number: {}", buildNumber);

            // 3. Compile
            compile();

            log.info("Build successful!");
            System.exit(0);

        } catch (Exception e) {
            log.error("Build failed: {}", e.getMessage(), e);
            System.exit(1);
        }
    }

    private static void ensureDirectories() {
        try {
            // Build number directory
            Files.createDirectories(BUILD_NUMBER_FILE.getParent());

            // Logs directory
            Path logDir = WORKING_DIR.resolve("logs").resolve(BuildCLI.class.getName());
            Files.createDirectories(logDir);

            // Output directory
            Files.createDirectories(WORKING_DIR.resolve("out"));

            // Runtime data directory (for sources.txt argfile)
            Files.createDirectories(WORKING_DIR.resolve("data_runtime"));

        } catch (IOException e) {
            System.err.println("Failed to create required directories: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void clean() throws Exception {
        Path outDir = WORKING_DIR.resolve("out");

        if (!Files.exists(outDir)) {
            log.info("out/ does not exist, creating it");
            Files.createDirectories(outDir);
            return;
        }

        log.info("Cleaning out/...");
        ProcessBuilder pb = new ProcessBuilder("cmd", "/c", "rmdir", "/s", "/q", outDir.toString());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        int exit = p.waitFor();

        // rmdir may return non-zero but still succeed, so check if dir actually remains
        if (exit != 0 && Files.exists(outDir)) {
            throw new RuntimeException("Failed to delete out/, exit code: " + exit);
        }

        // Recreate the empty directory
        Files.createDirectories(outDir);
        log.info("Cleaned out/");
    }

    private static String updateBuildNumber() throws Exception {
        // Read version (create if missing)
        if (!Files.exists(VERSION_FILE)) {
            String versionSource = """
                package com.sodol.infra.buildnumber;

                /** Global version - bump manually when releasing */
                public class BuildVersion {
                    public static final String VALUE = "v1_01";
                }
                """;
            Files.createDirectories(VERSION_FILE.getParent());
            Files.writeString(VERSION_FILE, versionSource);
            log.info("Created {}", VERSION_FILE);
        }

        String version = extractValue(VERSION_FILE);
        if (version == null) {
            throw new RuntimeException("Could not read version from " + VERSION_FILE);
        }

        // Read counter (create stub if missing)
        int counter = 0;
        if (!Files.exists(BUILD_NUMBER_FILE)) {
            String stubSource = """
                package com.sodol.infra.buildnumber;

                /** Generated by BuildCLI - DO NOT EDIT */
                public class BuildNumber {
                    public static final String VALUE = "bootstrap";
                }
                """;
            Files.createDirectories(BUILD_NUMBER_FILE.getParent());
            Files.writeString(BUILD_NUMBER_FILE, stubSource);
            log.info("Created stub {}", BUILD_NUMBER_FILE);
        } else {
            String buildNumber = extractValue(BUILD_NUMBER_FILE);
            if (buildNumber != null) {
                Matcher m = COUNTER_PATTERN.matcher(buildNumber);
                if (m.find()) {
                    counter = Integer.parseInt(m.group(1));
                }
            }
        }

        // Increment and generate
        counter++;
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm"));
        String buildNumber = String.format("%s__%s__%03d", version, timestamp, counter);

        // Write BuildNumber.java
        String source = """
            package com.sodol.infra.buildnumber;

            /** Generated by BuildCLI - DO NOT EDIT */
            public class BuildNumber {
                public static final String VALUE = "%s";
            }
            """.formatted(buildNumber);
        Files.createDirectories(BUILD_NUMBER_FILE.getParent());
        Files.writeString(BUILD_NUMBER_FILE, source);

        return buildNumber;
    }

    private static String extractValue(Path file) throws Exception {
        String content = Files.readString(file);
        Matcher m = VALUE_PATTERN.matcher(content);
        return m.find() ? m.group(1) : null;
    }

    private static void compile() throws Exception {
        // Create out/
        Path outDir = WORKING_DIR.resolve("out");
        Files.createDirectories(outDir);
        log.info("Created {}", outDir);

        // Build classpath from lib/*.jar
        Path libDir = WORKING_DIR.resolve("lib");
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
        log.info("Found {} JAR files", jars.size());

        // Find all source files
        Path srcDir = WORKING_DIR.resolve("src/main/java");
        List<String> sourceFiles;
        try (Stream<Path> paths = Files.walk(srcDir)) {
            sourceFiles = paths
                .filter(p -> p.toString().endsWith(".java"))
                .map(Path::toString)
                .collect(Collectors.toList());
        }

        if (sourceFiles.isEmpty()) {
            throw new RuntimeException("No source files found in " + srcDir);
        }
        log.info("Compiling {} source files...", sourceFiles.size());

        // Write sources to argfile
        Path argFile = WORKING_DIR.resolve("data_runtime/sources.txt");
        Files.createDirectories(argFile.getParent());
        Files.writeString(argFile, String.join("\n", sourceFiles));

        // Run javac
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
        javacArgs.add("@" + argFile);

        log.info("javac command: {}", String.join(" ", javacArgs));

        ProcessBuilder pb = new ProcessBuilder(javacArgs);
        pb.redirectErrorStream(true);
        Process process = pb.start();

        StringBuilder output = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                output.append(line).append("\n");
                log.info("{}", line);
            }
        }

        int exitCode = process.waitFor();
        if (exitCode != 0) {
            throw new RuntimeException("Compilation failed:\n" + output);
        }

        log.info("Compilation successful!");
    }

    /**
     * Simple in-memory appender for buffering early log events.
     */
    static class InMemoryAppender extends AppenderBase<ILoggingEvent> {
        private final List<ILoggingEvent> buffer = new ArrayList<>();

        @Override
        protected void append(ILoggingEvent event) {
            buffer.add(event);
        }

        public List<ILoggingEvent> getBuffer() {
            return buffer;
        }
    }

    /**
     * Configures Logback for file and UI output.
     * File path: logs/<full.package.ClassName>/<ClassName>.log
     * Format: [yyyy-MM-dd HH:mm:ss.fff] [LEVEL] Message
     * Rotation: keeps 3 files
     */
    static class AppLogger {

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
        private static InMemoryAppender earlyAppender;

        // Log pattern - matches guide spec
        private static final String LOG_PATTERN_LINE = "[%date{yyyy-MM-dd HH:mm:ss.SSS}] [%level] [%class.%method:%line] %msg%n";
        private static final String LOG_PATTERN_METHOD = "[%date{yyyy-MM-dd HH:mm:ss.SSS}] [%level] [%class.%method] %msg%n";
        private static final String LOG_PATTERN_CLASS = "[%date{yyyy-MM-dd HH:mm:ss.SSS}] [%level] [%class] %msg%n";

        private static String logPattern = LOG_PATTERN_LINE;

        // Timestamp format for log file names
        private static final DateTimeFormatter LOG_FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss");

        /**
         * Stage 0: Initialize in-memory-only logging.
         */
        public static synchronized void initializeInMemoryOnly() {
            LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
            context.reset();

            earlyAppender = new InMemoryAppender();
            earlyAppender.setContext(context);
            earlyAppender.setName("EARLY_BUFFER");
            earlyAppender.start();

            ch.qos.logback.classic.Logger rootLogger = context.getLogger(ch.qos.logback.classic.Logger.ROOT_LOGGER_NAME);
            rootLogger.setLevel(Level.TRACE);
            rootLogger.addAppender(earlyAppender);
        }

        /**
         * Stage 1: Initialize basic logging with hardcoded defaults.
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

            // Detach early appender
            if (earlyAppender != null) {
                earlyAppender.stop();
            }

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
         * Flush early buffered logs to all currently attached appenders.
         */
        public static synchronized void flushEarlyLogs() {
            if (earlyAppender == null) {
                return;
            }

            LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
            ch.qos.logback.classic.Logger rootLogger = context.getLogger(ch.qos.logback.classic.Logger.ROOT_LOGGER_NAME);

            for (ILoggingEvent event : earlyAppender.getBuffer()) {
                rootLogger.callAppenders(event);
            }

            earlyAppender = null;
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
