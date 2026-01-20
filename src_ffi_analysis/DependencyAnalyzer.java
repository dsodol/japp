import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.ConsoleAppender;
import ch.qos.logback.core.rolling.FixedWindowRollingPolicy;
import ch.qos.logback.core.rolling.RollingFileAppender;
import ch.qos.logback.core.rolling.SizeBasedTriggeringPolicy;
import ch.qos.logback.core.util.FileSize;
import javassist.ClassPool;
import javassist.CtClass;
import javassist.NotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;

/**
 * CLI utility to analyze class dependencies using Javassist.
 *
 * Usage:
 *   java DependencyAnalyzer.java &lt;className&gt;                        - direct dependencies only
 *   java DependencyAnalyzer.java &lt;className&gt; --full                 - full transitive graph
 *   java DependencyAnalyzer.java &lt;className&gt; --filter &lt;pkg&gt;         - filtered output
 *   java DependencyAnalyzer.java &lt;className&gt; --filter &lt;pkg&gt; --copy  - copy and repackage FFI files
 *
 * Example:
 *   java -cp "lib/*" src_ffi_analysis/DependencyAnalyzer.java com.sodol.japp.webview2.DS_WebView2 --full
 *   java -cp "lib/*" src_ffi_analysis/DependencyAnalyzer.java com.sodol.japp.webview2.DS_WebView2 --filter dev.webview2.ffi
 *   java -cp "lib/*" src_ffi_analysis/DependencyAnalyzer.java com.sodol.japp.webview2.DS_WebView2 --filter dev.webview2.ffi --copy
 *
 * --copy mode:
 *   Copies source files from src_ref/dev/webview2/ffi/ to src/main/java/com/sodol/japp/webview2/ffi/
 *   and changes package declaration from dev.webview2.ffi to com.sodol.japp.webview2.ffi
 *
 * Output:
 *   src_ffi_analysis/output/&lt;SimpleClassName&gt;_deps.txt       (direct)
 *   src_ffi_analysis/output/&lt;SimpleClassName&gt;_full_deps.txt  (transitive)
 */
public class DependencyAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");
    private static final Path OUTPUT_DIR = WORKING_DIR.resolve("src_ffi_analysis/output");
    private static final Path OUT_DIR = WORKING_DIR.resolve("out");

    // FFI copy settings
    private static final Path SRC_REF_FFI = WORKING_DIR.resolve("src_ref/dev/webview2/ffi");
    private static final Path TARGET_FFI = WORKING_DIR.resolve("src/main/java/com/sodol/japp/webview2/ffi");
    private static final String OLD_PACKAGE = "package dev.webview2.ffi;";
    private static final String NEW_PACKAGE = "package com.sodol.japp.webview2.ffi;";

    private static ClassPool pool;

    public static void main(String[] args) throws Exception {
        // Initialize logging first
        AppLogger.initializeWithConsole(WORKING_DIR, DependencyAnalyzer.class, Level.INFO);

        if (args.length < 1) {
            log.error("Usage: java DependencyAnalyzer.java <className> [--full] [--filter <package>]");
            log.error("  --full            Transitive dependency analysis (default: direct only)");
            log.error("  --filter <pkg>    Only output classes starting with <pkg>");
            System.exit(1);
        }

        String className = args[0];
        boolean fullAnalysis = false;
        String filterPrefix = null;
        boolean copyMode = false;

        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("--full")) {
                fullAnalysis = true;
            } else if (args[i].equals("--filter") && i + 1 < args.length) {
                filterPrefix = args[++i];
            } else if (args[i].equals("--copy")) {
                copyMode = true;
            }
        }

        log.info("Analyzing dependencies for: {}", className);
        log.info("Mode: {}", fullAnalysis ? "FULL TRANSITIVE" : "DIRECT ONLY");
        if (filterPrefix != null) {
            log.info("Filter: {}*", filterPrefix);
        }
        if (copyMode) {
            log.info("Copy mode: ENABLED");
        }

        // Setup ClassPool
        pool = new ClassPool();

        if (Files.exists(OUT_DIR)) {
            pool.appendClassPath(OUT_DIR.toString());
            log.info("Added classpath: out/");
        }

        Path libDir = WORKING_DIR.resolve("lib");
        if (Files.exists(libDir)) {
            try (var stream = Files.list(libDir)) {
                stream.filter(p -> p.toString().endsWith(".jar"))
                      .forEach(jar -> {
                          try {
                              pool.appendClassPath(jar.toString());
                          } catch (NotFoundException e) {
                              log.warn("Could not add JAR: {}", jar.getFileName());
                          }
                      });
            }
        }

        // Verify target class exists
        try {
            pool.get(className);
        } catch (NotFoundException e) {
            log.error("Target class not found: {}", className);
            log.error("Make sure the project is compiled first.");
            System.exit(1);
        }

        // Filter implies full analysis (search everything, filter output)
        if (fullAnalysis || filterPrefix != null) {
            runFullAnalysis(className, filterPrefix, copyMode);
        } else {
            runDirectAnalysis(className, null);
        }
    }

    private static void runDirectAnalysis(String className, String filterPrefix) throws Exception {
        CtClass ctClass = pool.get(className);
        Collection<String> refs = ctClass.getRefClasses();

        if (refs == null) {
            log.error("getRefClasses() returned null");
            System.exit(1);
        }

        // Filter for output (inner classes -> top level)
        Set<String> filtered = filterForOutput(new TreeSet<>(refs), filterPrefix);
        List<String> sorted = filtered.stream().sorted().toList();

        String simpleClassName = className.substring(className.lastIndexOf('.') + 1);
        String suffix = filterPrefix != null ? "_" + filterPrefix.replace('.', '_') : "";
        Path outputFile = OUTPUT_DIR.resolve(simpleClassName + suffix + "_deps.txt");
        Files.createDirectories(OUTPUT_DIR);
        Files.write(outputFile, sorted);

        log.info("Found {} dependencies{}", sorted.size(),
            filterPrefix != null ? " (filtered from " + refs.size() + ")" : "");
        log.info("Output: {}", outputFile);
    }

    private static void runFullAnalysis(String className, String filterPrefix, boolean copyMode) throws Exception {
        Set<String> visited = new HashSet<>();
        Set<String> projectClasses = new TreeSet<>();
        Set<String> jarClasses = new TreeSet<>();
        Set<String> jdkClasses = new TreeSet<>();

        Queue<String> queue = new LinkedList<>();
        queue.add(className);

        while (!queue.isEmpty()) {
            String current = queue.poll();

            if (visited.contains(current)) continue;
            visited.add(current);

            // Classify and handle JDK classes
            if (isJdkClass(current)) {
                jdkClasses.add(current);
                continue;  // Don't recurse into JDK
            }

            // Try to load the class
            CtClass ctClass;
            try {
                ctClass = pool.get(current);
            } catch (NotFoundException e) {
                log.error("Missing dependency: {}", current);
                log.error("This class is required but not found on classpath.");
                log.error("Check that all JARs are in lib/ and project is compiled.");
                System.exit(1);
                return;
            }

            // Classify as project or JAR class
            if (isProjectClass(current)) {
                projectClasses.add(current);
            } else {
                jarClasses.add(current);
            }

            // Get references and queue them
            Collection<String> refs = ctClass.getRefClasses();
            if (refs != null) {
                for (String ref : refs) {
                    if (!visited.contains(ref)) {
                        queue.add(ref);
                    }
                }
            }
        }

        // Apply filter for output (search was unfiltered)
        // Inner classes converted to top-level: Foo$Bar -> Foo
        Set<String> filteredProject = filterForOutput(projectClasses, filterPrefix);
        Set<String> filteredJar = filterForOutput(jarClasses, filterPrefix);
        Set<String> filteredJdk = filterForOutput(jdkClasses, filterPrefix);

        // Write output
        List<String> output = new ArrayList<>();
        output.add("=== Full Dependency Graph ===");
        output.add("Target: " + className);
        if (filterPrefix != null) {
            output.add("Filter: " + filterPrefix + "*");
            output.add("(Full search performed, output filtered)");
        }
        output.add("");

        output.add("PROJECT CLASSES (" + filteredProject.size() + "):");
        for (String c : filteredProject) {
            output.add("  " + c);
        }
        output.add("");

        output.add("JAR CLASSES (" + filteredJar.size() + "):");
        for (String c : filteredJar) {
            output.add("  " + c);
        }
        output.add("");

        output.add("JDK CLASSES (" + filteredJdk.size() + "):");
        for (String c : filteredJdk) {
            output.add("  " + c);
        }
        output.add("");

        int filteredTotal = filteredProject.size() + filteredJar.size() + filteredJdk.size();
        int fullTotal = projectClasses.size() + jarClasses.size() + jdkClasses.size();
        output.add("TOTAL: " + filteredTotal + " classes" +
            (filterPrefix != null ? " (filtered from " + fullTotal + ")" : ""));

        String simpleClassName = className.substring(className.lastIndexOf('.') + 1);
        String suffix = filterPrefix != null ? "_" + filterPrefix.replace('.', '_') : "_full";
        Path outputFile = OUTPUT_DIR.resolve(simpleClassName + suffix + "_deps.txt");
        Files.createDirectories(OUTPUT_DIR);
        Files.write(outputFile, output);

        log.info("PROJECT CLASSES: {}", filteredProject.size());
        log.info("JAR CLASSES:     {}", filteredJar.size());
        log.info("JDK CLASSES:     {}", filteredJdk.size());
        log.info("TOTAL:           {}{}", filteredTotal,
            filterPrefix != null ? " (filtered from " + fullTotal + ")" : "");
        log.info("Output: {}", outputFile);

        // Copy mode: copy FFI files and repackage
        // Use RAW class names (with $), not filtered top-level names
        if (copyMode && filterPrefix != null && filterPrefix.equals("dev.webview2.ffi")) {
            Set<String> rawFfiClasses = new TreeSet<>();
            for (String c : projectClasses) {
                if (c.startsWith(filterPrefix)) rawFfiClasses.add(c);
            }
            for (String c : jarClasses) {
                if (c.startsWith(filterPrefix)) rawFfiClasses.add(c);
            }
            copyFfiFiles(rawFfiClasses);
        } else if (copyMode) {
            log.warn("--copy only works with --filter dev.webview2.ffi");
        }
    }

    private static void copyFfiFiles(Set<String> classes) throws Exception {
        log.info("=== Copying FFI files ===");
        log.info("From: {}", SRC_REF_FFI);
        log.info("To:   {}", TARGET_FFI);

        Files.createDirectories(TARGET_FFI);

        int copied = 0;
        int notFound = 0;

        for (String className : classes) {
            // Extract simple class name from fully qualified name
            String simpleName = className.substring(className.lastIndexOf('.') + 1);
            Path srcFile = SRC_REF_FFI.resolve(simpleName + ".java");
            Path dstFile = TARGET_FFI.resolve(simpleName + ".java");

            if (!Files.exists(srcFile)) {
                log.debug("NOT FOUND (inner class or external): {}", srcFile.getFileName());
                notFound++;
                continue;
            }

            // Read, replace package, write
            String content = Files.readString(srcFile);
            String modified = content.replace(OLD_PACKAGE, NEW_PACKAGE);
            Files.writeString(dstFile, modified);

            log.info("Copied: {}.java", simpleName);
            copied++;
        }

        log.info("Copied: {} files", copied);
        if (notFound > 0) {
            log.debug("Not found (inner classes/external): {} entries", notFound);
        }
    }

    private static Set<String> filterForOutput(Set<String> classes, String prefix) {
        Set<String> result = new TreeSet<>();
        for (String c : classes) {
            if (prefix != null && !c.startsWith(prefix)) {
                continue;
            }
            // Convert inner class to top-level: Foo$Bar -> Foo
            String topLevel = c.contains("$") ? c.substring(0, c.indexOf('$')) : c;
            result.add(topLevel);
        }
        return result;
    }

    private static boolean isJdkClass(String className) {
        return className.startsWith("java.")
            || className.startsWith("javax.")
            || className.startsWith("sun.")
            || className.startsWith("jdk.")
            || className.startsWith("com.sun.");
    }

    private static boolean isProjectClass(String className) {
        // Check if .class file exists in out/ directory
        String classFilePath = className.replace('.', '/') + ".class";
        return Files.exists(OUT_DIR.resolve(classFilePath));
    }

    /**
     * Configures Logback for file and console output.
     * File path: logs/<full.package.ClassName>/<ClassName>_running_<PID>.log
     * Format: [yyyy-MM-dd HH:mm:ss.fff] [LEVEL] Message
     * Rotation: keeps 3 files
     */
    static class AppLogger {

        private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

        private static Path workingDirectory;
        private static boolean initialized = false;
        private static Path currentLogFile;
        private static String simpleClassName;

        private static final String LOG_PATTERN = "[%date{yyyy-MM-dd HH:mm:ss.SSS}] [%level] [%class.%method:%line] %msg%n";
        private static final DateTimeFormatter LOG_FILE_TIMESTAMP = DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss");

        /**
         * Initialize logging with console output. Useful for CLI utility apps.
         */
        public static synchronized void initializeWithConsole(Path wd, Class<?> mainClass, Level level) {
            if (initialized) {
                return;
            }

            workingDirectory = wd;

            LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
            context.reset();

            // Create logs directory
            String fullClassName = mainClass.getName();
            simpleClassName = mainClass.getSimpleName();
            Path logDir = wd.resolve("logs").resolve(fullClassName);
            try {
                Files.createDirectories(logDir);
            } catch (IOException e) {
                System.err.println("Failed to create log directory: " + logDir);
                throw new RuntimeException(e);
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

            // Create console appender
            ConsoleAppender<ILoggingEvent> consoleAppender = new ConsoleAppender<>();
            consoleAppender.setContext(context);
            PatternLayoutEncoder consoleEncoder = new PatternLayoutEncoder();
            consoleEncoder.setContext(context);
            consoleEncoder.setPattern("[%date{HH:mm:ss.SSS}] [%level] %msg%n");
            consoleEncoder.start();
            consoleAppender.setEncoder(consoleEncoder);
            consoleAppender.start();

            // Configure root logger
            ch.qos.logback.classic.Logger rootLogger = context.getLogger(ch.qos.logback.classic.Logger.ROOT_LOGGER_NAME);
            rootLogger.detachAndStopAllAppenders();
            rootLogger.addAppender(fileAppender);
            rootLogger.addAppender(consoleAppender);
            rootLogger.setLevel(level);

            initialized = true;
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
                                System.err.println("Could not rotate log (locked?): " + runningFile.getFileName() + "; skipping.");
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
            encoder.setPattern(LOG_PATTERN);
            encoder.start();
            appender.setEncoder(encoder);

            appender.start();
            return appender;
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
