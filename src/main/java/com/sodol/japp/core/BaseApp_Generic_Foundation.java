package com.sodol.japp.core;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppArgs;
import com.sodol.infra.AppLogger;
import com.sodol.infra.buildnumber.BuildNumber;
import com.sodol.infra.windows.Kernel32;
import com.sodol.infra.windows.User32;
import com.sodol.japp.core.cfg.AppCfgJson;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

public class BaseApp_Generic_Foundation implements DS_Cfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected Path workingDirectory;
    protected boolean noDebugApiFlag;
    protected AppArgs appArgs;

    @DS_ORM
    protected String cloudStoragePath = System.getProperty("user.home")+"\\OneDrive\\.japp";

    @DS_ORM
    protected String perMachineStoragePath = System.getProperty("user.home")+"\\.japp";

    // Single-instance enforcement (held for process lifetime)
    private static Arena mutexArena;
    private static MemorySegment mutexHandle;

    protected List<String> appClasses;

    protected LoggingCfg loggingCfg = new LoggingCfg();

    // Direct Map instead of wrapper class
    protected Map<String, LoggingClassLevelsRowCfg> loggingClassLevels = new LinkedHashMap<>();

    public void initLoggingStage2() {
        AppLogger.LogDetailLevel detail = AppLogger.LogDetailLevel.LINE;
        AppLogger.LoggingMode mode = AppLogger.LoggingMode.CLASS;
        Level level = loggingCfg.loggingLevel.toLogbackLevel();

        // Apply global settings
        AppLogger.reconfigure(detail, mode, level);
        AppLogger.setAppLogLevel(level);

        // If per-class mode, apply individual class/package levels
        if (mode == AppLogger.LoggingMode.CLASS) {
            for (Map.Entry<String, LoggingClassLevelsRowCfg> entry : loggingClassLevels.entrySet()) {
                DS_LoggingLevel lvl = entry.getValue().loggingLevel;
                if (lvl == DS_LoggingLevel.DEFAULT) {
                    AppLogger.clearClassLogLevel(entry.getKey());
                } else {
                    AppLogger.setClassLogLevel(entry.getKey(), lvl.toLogbackLevel());
                }
            }
        }

    }

    public void initReadCmdLineArgs(String[] args) {
        AppLogger.initializeUIAppenderOnly();

        this.appArgs = new AppArgs(args);

        // Consume --wd (required)
        String wdValue = appArgs.consumeOption("--wd");
        if (wdValue == null) {
            throw new RuntimeException("--wd <path> is required");
        }
        this.workingDirectory = Path.of(wdValue);

        if (!Files.exists(workingDirectory)) {
            throw new RuntimeException("Working directory does not exist: " + workingDirectory);
        }
        if (!Files.isDirectory(workingDirectory)) {
            throw new RuntimeException("Working directory path is not a directory: " + workingDirectory);
        }

        // Consume --no-debug-api
        noDebugApiFlag = appArgs.consumeSwitch("--no-debug-api");

        // ------------------ AppCfg

        AppCfgJson.init(getWorkingDirectory().resolve("data_runtime"), this.getClass());

        ///////////////////////// Logging levels

        scanClasses();

        loggingCfg.loadCfg();

        // Load directly using row class
        loggingClassLevels = new LinkedHashMap<>();
        AppCfgJson.load(loggingClassLevels, LoggingClassLevelsRowCfg.class);

        initLoggingStage2();

        ///////////////////////// File logging

        AppLogger.initializeBasic(getWorkingDirectory(), this.getClass());

        log.info("Starting {} [{}], PID={}", this.getClass().getSimpleName(), BuildNumber.VALUE, ProcessHandle.current().pid());
    }

    public void initArgsAndLogging(String[] args) {
        AppLogger.initializeUIAppenderOnly();

        this.appArgs = new AppArgs(args);

        // Consume --wd (required)
        String wdValue = appArgs.consumeOption("--wd");
        if (wdValue == null) {
            throw new RuntimeException("--wd <path> is required");
        }
        this.workingDirectory = Path.of(wdValue);

        if (!Files.exists(workingDirectory)) {
            throw new RuntimeException("Working directory does not exist: " + workingDirectory);
        }
        if (!Files.isDirectory(workingDirectory)) {
            throw new RuntimeException("Working directory path is not a directory: " + workingDirectory);
        }

        // Consume --no-debug-api
        noDebugApiFlag = appArgs.consumeSwitch("--no-debug-api");

        // ------------------ AppCfg

        AppCfgJson.init(getWorkingDirectory().resolve("data_runtime"), this.getClass());

        ///////////////////////// Logging levels

        scanClasses();

        loggingCfg.loadCfg();

        // Load directly using row class
        loggingClassLevels = new LinkedHashMap<>();
        AppCfgJson.load(loggingClassLevels, LoggingClassLevelsRowCfg.class);

        initLoggingStage2();

        ///////////////////////// File logging

        AppLogger.initializeBasic(getWorkingDirectory(), this.getClass());

        log.info("Starting {} [{}], PID={}", this.getClass().getSimpleName(), BuildNumber.VALUE, ProcessHandle.current().pid());
    }

    public AppArgs getAppArgs() {
        return appArgs;
    }

    public boolean isNoDebugApiFlag() {
        return noDebugApiFlag;
    }

    public Path getWorkingDirectory() {
        return workingDirectory;
    }

    public String getAppName() {
        return this.getClass().getSimpleName();
    }

    /**
     * Returns the AppUserModelID for this application.
     * Used by Windows for taskbar grouping, jump lists, and toast notifications.
     * GUI apps should call Display.setAppName(getAppUserModelID()) before creating Display.
     */
    protected String getAppUserModelID() {
        return this.getClass().getName();
    }

    /**
     * Sanitize a path for use in a mutex name.
     * Replaces characters that are invalid in mutex names.
     */
    protected String sanitizePathForMutex(Path path) {
        return path.toAbsolutePath().toString()
                .replace(':', '_')
                .replace('\\', '_')
                .replace('/', '_');
    }

    /**
     * Check for single instance using Windows mutex.
     * If another instance is running, optionally activates its window and exits.
     *
     * @param mutexName Global mutex name (e.g., "Global\\com_sodol_japp_core_BaseApp_C_Users_...")
     * @param windowIdentifier Window identifier (title prefix or AppUserModelID)
     * @param useAppUserModelID If true, use AppUserModelID to find window; if false, use title prefix
     */
    protected void checkSingleInstance(String mutexName, String windowIdentifier, boolean useAppUserModelID) {
        log.info("Single-instance check: mutex={}, pid={}, windowIdentifier={}", mutexName, ProcessHandle.current().pid(), windowIdentifier);

        mutexArena = Arena.ofAuto();
        mutexHandle = Kernel32.TryAcquireMutex(mutexArena, mutexName);

        log.info("TryAcquireMutex result: {}",
                mutexHandle == null ? "NULL (another instance running)" :
                        "handle=0x" + Long.toHexString(mutexHandle.address()));

        if (mutexHandle == null) {
            log.info("Another instance detected");

            // Try to find and activate existing window
            MemorySegment hwnd = null;
            if (useAppUserModelID) {
                log.trace("Using AppUserModelID");
                hwnd = User32.FindWindowByAppUserModelID(windowIdentifier);
            } else {
                log.trace("Using window prefix");
                hwnd = User32.FindWindowByPrefix(windowIdentifier);
            }

            if (hwnd != null && hwnd.address() != 0) {
                log.info("Found existing window, activating");
                User32.ActivateWindow(hwnd);
            } else {
                log.info("No window found to activate (may be CLI app or hidden)");
            }

            log.info("Exiting (single-instance enforcement)");
            System.exit(0);
        }

        log.info("Mutex acquired, proceeding with startup");
    }

    /**
     * Enforce single instance using Windows mutex based on app class and working directory.
     *
     * <h3>CLI App Flow:</h3>
     * <ol>
     *   <li>Attempt to acquire mutex: {@code Global\{className}_{sanitizedWorkingDir}}</li>
     *   <li>If mutex acquired - proceed with startup</li>
     *   <li>If mutex fails (another instance running):
     *     <ul>
     *       <li>Search for existing window using title prefix (class simple name)</li>
     *       <li>If window found - activate it (restore, bring to foreground)</li>
     *       <li>If no window - log and continue to exit</li>
     *     </ul>
     *   </li>
     *   <li>Exit process</li>
     * </ol>
     *
     * <p>CLI apps may or may not have a window (console window, spawned GUI, etc.).
     * Title prefix matching is used because CLI apps don't set AppUserModelID.</p>
     *
     * <p>GUI apps override this method to use AppUserModelID-based window finding,
     * which is more reliable than title matching.</p>
     *
     * <p>Subclasses override with empty body to allow multiple instances.</p>
     */
    protected void enforceSingleInstance() {
        String className = this.getClass().getName();
        String simpleName = this.getClass().getSimpleName();
        String wdSanitized = sanitizePathForMutex(workingDirectory);

        String mutexName = "Global\\" + className.replace('.', '_') + "_" + wdSanitized;

        // CLI apps use title prefix (usually won't find a window)
        checkSingleInstance(mutexName, simpleName, false);
    }

    public String getCloudStoragePath() {
        return cloudStoragePath;
    }

    public String getPerMachineStoragePath() {
        return perMachineStoragePath;
    }

    /**
     * Get the logging class levels map for tab producers.
     */
    public Map<String, LoggingClassLevelsRowCfg> getLoggingClassLevels() {
        return loggingClassLevels;
    }

    /**
     * Save logging class levels.
     */
    public void saveLoggingClassLevels() {
        AppCfgJson.save(loggingClassLevels, LoggingClassLevelsRowCfg.class);
    }

    /**
     * Scan classpath for com.sodol.* classes.
     * Called once at startup, result cached in sodolClasses.
     */
    protected void scanClasses() {
        List<String> classes = new ArrayList<>();

        String classpath = System.getProperty("java.class.path");
        if (classpath == null || classpath.isEmpty()) {
            log.warn("java.class.path is empty");
            return;
        }

        String[] entries = classpath.split(File.pathSeparator);
        for (String entry : entries) {
            File file = new File(entry);
            if (!file.exists()) continue;

            if (file.isDirectory()) {
                scanDirectory(file, "", classes);
            } else if (entry.endsWith(".jar")) {
                // Skip third-party JARs in lib/ folder
                if (entry.contains(File.separator + "lib" + File.separator)) {
                    continue;
                }
                scanJar(file, classes);
            }
        }

        classes.sort(String::compareTo);
        appClasses = classes;
    }
    private static void scanDirectory(File dir, String packagePrefix, List<String> classes) {
        File[] files = dir.listFiles();
        if (files == null) return;

        for (File file : files) {
            if (file.isDirectory()) {
                String newPrefix = packagePrefix.isEmpty() ? file.getName() : packagePrefix + "." + file.getName();
                scanDirectory(file, newPrefix, classes);
            } else if (file.getName().endsWith(".class") && !file.getName().contains("$")) {
                String className;
                if (packagePrefix.isEmpty()) {
                    className = file.getName().replace(".class", "");
                } else {
                    className = packagePrefix + "." + file.getName().replace(".class", "");
                }
                if (className.startsWith("com.sodol.")) {
                    classes.add(className);
                }
            }
        }
    }

    private static void scanJar(File jarFile, List<String> classes) {
        try (JarFile jar = new JarFile(jarFile)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.endsWith(".class") && name.startsWith("com/sodol/") && !name.contains("$")) {
                    String className = name.replace("/", ".").replace(".class", "");
                    if (!classes.contains(className)) {
                        classes.add(className);
                    }
                }
            }
        } catch (Exception e) {
            log.error("Failed to scan JAR {}: {}", jarFile.getName(), e.getMessage());
            throw new RuntimeException("\"Failed to scan JAR", e);
        }
    }

}
