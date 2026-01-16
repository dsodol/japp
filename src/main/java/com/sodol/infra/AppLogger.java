package com.sodol.infra;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.FileAppender;
import ch.qos.logback.core.ConsoleAppender;
import ch.qos.logback.core.rolling.FixedWindowRollingPolicy;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.SizeBasedTriggeringPolicy;
import ch.qos.logback.core.util.FileSize;
import org.slf4j.LoggerFactory;

import java.io.IOException;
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
import java.util.stream.Stream;

/**
 * Configures Logback for file and UI output.
 * File path: logs/<full.package.ClassName>/<ClassName>.log
 * Format: [yyyy-MM-dd HH:mm:ss.fff] [LEVEL] Message
 * Rotation: keeps 3 files
 */
public class AppLogger {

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
    private static final org.slf4j.Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static Path workingDirectory;
    private static final Map<String, Level> classLogLevels = new ConcurrentHashMap<>();
    private static boolean initialized = false;
    private static Path currentLogFile;
    private static String simpleClassName;
    private static InMemoryAppender earlyAppender;

    // Log pattern - matches guide spec
    // Default includes full class path, method, line number
    private static final String LOG_PATTERN_LINE = "[%date{yyyy-MM-dd HH:mm:ss.SSS}] [%level] [%class.%method:%line] %msg%n";
    private static final String LOG_PATTERN_METHOD = "[%date{yyyy-MM-dd HH:mm:ss.SSS}] [%level] [%class.%method] %msg%n";
    private static final String LOG_PATTERN_CLASS = "[%date{yyyy-MM-dd HH:mm:ss.SSS}] [%level] [%class] %msg%n";
    
    private static String logPattern = LOG_PATTERN_LINE;
    
    // Timestamp format for log file names
    private static final DateTimeFormatter LOG_FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss");

    /**
     * Stage 0: Initialize in-memory-only logging.
     * Captures all log events in a buffer with no output (no console, no file).
     * Call this before loading settings that need logging but before file logging is configured.
     * After file logging is ready, the buffer is automatically flushed.
     *
     * This solves the chicken-and-egg problem where AppSettingsJson wants to log,
     * but logging configuration comes from AppSettingsJson.
     */
    public static synchronized void initializeInMemoryOnly() {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        context.reset();  // Clear any bootstrap config

        earlyAppender = new InMemoryAppender();
        earlyAppender.setContext(context);
        earlyAppender.setName("EARLY_BUFFER");
        earlyAppender.start();

        Logger rootLogger = context.getLogger(Logger.ROOT_LOGGER_NAME);
        rootLogger.setLevel(Level.TRACE);  // Capture everything
        rootLogger.addAppender(earlyAppender);
    }

    /**
     * Stage 1: Initialize basic logging with hardcoded defaults.
     * Call this BEFORE SQLite initialization to capture database startup.
     * Uses TRACE level for com.sodol and LINE detail pattern.
     *
     * @param wd Working directory for log files
     * @param mainClass The main class (used for log file path)
     */
    public static synchronized void initializeBasic(Path wd, Class<?> mainClass) {
        initialize(wd, mainClass, LogDetailLevel.LINE, null, null);
    }

    /**
     * Initialize the logging system with default detail level (LINE).
     * @param wd Working directory for log files
     * @param mainClass The main class (used for log file path)
     */
    public static synchronized void initialize(Path wd, Class<?> mainClass) {
        initialize(wd, mainClass, LogDetailLevel.LINE, null, null);
    }

    /**
     * Initialize the logging system.
     * @param wd Working directory for log files
     * @param mainClass The main class (used for log file path)
     * @param detailLevel Logging detail level
     */
    public static synchronized void initialize(Path wd, Class<?> mainClass, LogDetailLevel detailLevel) {
        initialize(wd, mainClass, detailLevel, null, null);
    }

    /**
     * Initialize the logging system with mode and level support.
     * @param wd Working directory for log files
     * @param mainClass The main class (used for log file path)
     * @param detailLevel Logging detail level
     * @param loggingMode APP for app-wide level, CLASS for per-class levels
     * @param appLogLevel Log level to use when mode is APP
     */
    public static synchronized void initialize(Path wd, Class<?> mainClass, LogDetailLevel detailLevel,
            LoggingMode loggingMode, Level appLogLevel) {
        if (initialized) {
            return;
        }

        if (loggingMode==null) {
            loggingMode = LoggingMode.CLASS;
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

        // Create new running log file with PID (unique per instance)
        long pid = ProcessHandle.current().pid();
        String logFileName = simpleClassName + "_running_" + pid + ".log";
        currentLogFile = logDir.resolve(logFileName);

        // Cleanup old logs (keep only 3)
        cleanupOldLogs(logDir, simpleClassName, 3);

        // Create file appender with rotation
        RollingFileAppender<ILoggingEvent> fileAppender = createFileAppender(context, currentLogFile, logDir, simpleClassName);

        // Configure root logger (UIAppender added separately via addUIAppender())
        Logger rootLogger = context.getLogger(Logger.ROOT_LOGGER_NAME);
        rootLogger.detachAndStopAllAppenders();
        rootLogger.addAppender(fileAppender);

        // Detach early appender (keep buffer for later flush via flushEarlyLogs())
        if (earlyAppender != null) {
            earlyAppender.stop();
            // Don't null it - flushEarlyLogs() will replay buffer and clear it
        }

        // Root logger at INFO silences third-party libraries (Jackson, SWT, etc.)
        rootLogger.setLevel(Level.INFO);

        // com.sodol.* gets the user's configured level
        Level sodolLevel = Level.TRACE;  // Default for CLASS mode
        if (loggingMode != LoggingMode.CLASS && appLogLevel != null) {
            sodolLevel = appLogLevel;
        }
        Logger sodolLogger = context.getLogger("com.sodol");
        sodolLogger.setLevel(sodolLevel);

        initialized = true;
        // PID logging moved to caller (after all appenders attached)
    }

    /**
     * Initialize logging with console output. Useful for CLI utility apps.
     * @param wd Working directory for log files
     * @param mainClass The main class (used for log file path)
     * @param level Log level (e.g., Level.INFO, Level.DEBUG)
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
        context.getLogger(Logger.ROOT_LOGGER_NAME).addAppender(console);
    }

    /**
     * Flush early buffered logs to all currently attached appenders.
     * Call this AFTER all appenders (file, UI, etc.) are attached to ensure
     * early logs appear everywhere.
     *
     * This replays buffered events through the root logger, so they go to
     * all attached appenders (file, UIAppender, etc.).
     */
    public static synchronized void flushEarlyLogs() {
        if (earlyAppender == null) {
            return;
        }

        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        Logger rootLogger = context.getLogger(Logger.ROOT_LOGGER_NAME);

        // Replay each buffered event to the root logger's appenders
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
                    // Handle collision if multiple running logs exist
                    int counter = 1;
                    while (Files.exists(oldFile)) {
                        oldName = baseName + "_old_" + timestamp + "_" + counter + ".log";
                        oldFile = runningFile.getParent().resolve(oldName);
                        counter++;
                    }
                    try {
                        Files.move(runningFile, oldFile);
                    } catch (IOException e) {
                        // File locked by another process - skip it
                        System.err.println("Could not rotate log (locked?): " + name+"; skipping.");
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
     * If the appender is a UIAppender, store it for listener management.
     */
    public static void addAppender(ch.qos.logback.core.Appender<ILoggingEvent> appender) {
        if (!initialized) {
            throw new IllegalStateException("Call initialize() first");
        }

        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        Logger rootLogger = context.getLogger(Logger.ROOT_LOGGER_NAME);
        rootLogger.addAppender(appender);

        }

    /**
     * Get the current log pattern (for configuring appenders externally).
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
        Logger logger = context.getLogger(className);
        logger.setLevel(level);
    }

    /**
     * Clear log level for a specific class, restoring inheritance from parent.
     */
    public static void clearClassLogLevel(String className) {
        classLogLevels.remove(className);
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        Logger logger = context.getLogger(className);
        logger.setLevel(null);
    }

    /**
     * Set app-wide log level (applies to com.sodol package logger).
     * Root logger stays at INFO to silence third-party libraries.
     */
    public static void setAppLogLevel(Level level) {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        Logger sodolLogger = context.getLogger("com.sodol");
        sodolLogger.setLevel(level);
        log.debug("App log level set to {}", level);
    }

    /**
     * Stage 2: Reconfigure logging after SQLite is available.
     * Applies user's mode and level settings from the database.
     * Does NOT change the encoder pattern (early logs stay in LINE format).
     *
     * @param detailLevel ignored (pattern stays as initialized)
     * @param loggingMode APP for app-wide level, CLASS for per-class levels
     * @param appLogLevel Log level to use when mode is APP
     */
    public static synchronized void reconfigure(LogDetailLevel detailLevel, LoggingMode loggingMode, Level appLogLevel) {
        if (!initialized) {
            log.warn("reconfigure() called before initialize() - ignoring");
            return;
        }

        // Apply mode/level to com.sodol logger
        // (per-class levels are applied separately via loadClassLogLevels)
        if (loggingMode != LoggingMode.CLASS && appLogLevel != null) {
            setAppLogLevel(appLogLevel);
        }
        // If mode is CLASS, leave com.sodol at TRACE - per-class levels will be applied next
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
     * Fatal error handler - prints to stderr with stack trace and throws RuntimeException.
     * Used for unrecoverable logging system errors.
     */
    private static void fatal(String message, Exception e) {
        System.err.println("FATAL: " + message);
        e.printStackTrace(System.err);
        throw new RuntimeException(message, e);
    }

    /**
     * Shutdown the logging system.
     * Renames the current running log file to old.
     */
    public static synchronized void shutdown() {
        if (!initialized || currentLogFile == null) {
            return;
        }

        log.info("Shutting down logging");

        // Stop appenders
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        Logger rootLogger = context.getLogger(Logger.ROOT_LOGGER_NAME);
        rootLogger.detachAndStopAllAppenders();

        // Rename running to old with timestamp
        if (Files.exists(currentLogFile)) {
            String name = currentLogFile.getFileName().toString();
            // Extract base name (e.g., "DSBaseApp" from "DSBaseApp_running_12345.log")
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
