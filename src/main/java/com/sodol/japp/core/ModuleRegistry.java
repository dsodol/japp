package com.sodol.japp.core;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.japp.core.cfg.AppCfgJson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * External modules: directories outside the application, compiled on their own, loaded at runtime.
 * Each is configured under Options &gt; Modules and stored as a {@link ModuleRowCfg} row; a module
 * may provide several subapps.
 *
 * <p>All modules share one loader whose parent is the application loader, and {@link ModuleLoader}
 * can take further directories after construction, so a module added in the dialog is loaded
 * straight away — no restart. One loader rather than one per module: modules can then see each
 * other, and a single loader can be the thread context loader, which is what library code
 * reflecting on module classes needs. The price is no isolation between modules.
 *
 * <p>A module's {@code module.json} names the subapps it provides, so they are registered whatever
 * their package. A module without a manifest has its subapps found by the same naming convention
 * the application uses for its own.
 *
 * <p>A module that cannot be loaded is skipped: {@link #addModule} reports the reason and returns
 * nothing, leaving the application and the other modules untouched. Loaders are never dropped, so
 * disabling a module, or picking up one that was recompiled, does need a restart.
 */
public class ModuleRegistry {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Prefix and suffix by which the application discovers its own subapps. */
    private static final String SUBAPP_PACKAGE = "com.sodol.japp.subapps.";
    private static final String SUBAPP_SUFFIX = "Subapp";

    private static final Map<String, ModuleRowCfg> modules = new LinkedHashMap<>();

    /**
     * Classes directories already in the loader. Keyed by directory rather than by module id:
     * the id is editable, and renaming one must not load the same classes a second time.
     */
    private static final Set<Path> loadedDirs = new HashSet<>();

    /** Every com.sodol class found in the loaded modules' class directories. */
    private static final List<String> moduleClasses = new ArrayList<>();

    /** Subapp classes the loaded modules provide. */
    private static final List<String> subappClasses = new ArrayList<>();

    /** Class name to the directory holding that module's resources. */
    private static final Map<String, Path> moduleDirByClass = new HashMap<>();

    private static ModuleLoader moduleLoader;

    private ModuleRegistry() {
    }

    /** Takes directories after construction, so modules can be added to a running application. */
    private static class ModuleLoader extends URLClassLoader {
        ModuleLoader(ClassLoader parent) {
            super("japp-modules", new URL[0], parent);
        }

        void add(URL url) {
            addURL(url);
        }
    }

    public static Map<String, ModuleRowCfg> getModules() {
        return modules;
    }

    public static List<String> getModuleClasses() {
        return moduleClasses;
    }

    public static List<String> getSubappClasses() {
        return subappClasses;
    }

    public static ClassLoader getModuleLoader() {
        return moduleLoader;
    }

    /** Whether this module's classes are already in the loader. */
    public static boolean isLoaded(ModuleRowCfg row) {
        return row != null && row.getClassesDir() != null && loadedDirs.contains(key(row));
    }

    /**
     * Subapp classes the configured modules claim, whether or not they loaded. A subapp row for a
     * class in neither this list nor the application's own discovery is a leftover of a module
     * that has been removed, and {@code BaseApp} drops it. A module that is merely disabled, or
     * that failed to build, still claims its subapps, so the enabled state survives.
     */
    public static List<String> getClaimedSubappClasses() {
        List<String> claimed = new ArrayList<>(subappClasses);
        for (ModuleRowCfg row : modules.values()) {
            try {
                if (row.getModuleDir() == null || !Files.isDirectory(row.getModuleDir())) continue;
                List<String> classes = new ArrayList<>();
                if (row.getClassesDir() != null && Files.isDirectory(row.getClassesDir())) {
                    scanClassesDir(row.getClassesDir().toFile(), "", classes);
                }
                for (String className : providedSubapps(row, classes)) {
                    if (!claimed.contains(className)) claimed.add(className);
                }
            } catch (Throwable t) {
                log.error("Cannot read the subapps claimed by module {}", row.getId(), t);
            }
        }
        return claimed;
    }

    private static Path key(ModuleRowCfg row) {
        return row.getClassesDir().toAbsolutePath().normalize();
    }

    /**
     * Read the configured modules and load the enabled ones. Called once at startup, before
     * subapps are discovered. A failure in one module does not stop the others.
     */
    public static void load() {
        modules.clear();
        loadedDirs.clear();
        moduleClasses.clear();
        subappClasses.clear();
        moduleDirByClass.clear();
        moduleLoader = new ModuleLoader(ModuleRegistry.class.getClassLoader());

        try {
            AppCfgJson.load(modules, ModuleRowCfg.class);
        } catch (Exception e) {
            log.error("Cannot read the module configuration; starting with no modules", e);
            modules.clear();
            return;
        }

        for (ModuleRowCfg row : modules.values()) {
            if (row.isEnabled()) {
                addModule(row);
            }
        }

        log.info("Modules: {} configured, {} loaded", modules.size(), loadedDirs.size());
    }

    /**
     * Load one module now and return the subapp classes it provides, empty when it could not be
     * loaded. Safe on a running application: the caller registers the returned classes, and the
     * user starts them from Options &gt; Subapps as for any other subapp.
     *
     * <p>Every failure is contained here. {@code Throwable} rather than {@code Exception} on
     * purpose: a module compiled against a different japp fails with {@code LinkageError}, and
     * that must not reach the application either.
     */
    public static List<String> addModule(ModuleRowCfg row) {
        if (row == null || row.getId() == null || row.getId().isBlank()) {
            log.error("Module with no id skipped");
            return List.of();
        }
        if (row.getClassesDir() != null && loadedDirs.contains(key(row))) {
            log.debug("Module {} is already loaded from {}", row.getId(), row.getClassesDir());
            return List.of();
        }
        if (moduleLoader == null) {
            moduleLoader = new ModuleLoader(ModuleRegistry.class.getClassLoader());
        }

        try {
            if (!isUsable(row)) {
                return List.of();
            }

            // The loader keeps whatever it is given, so the directories go in only once the
            // module has been found sound.
            List<URL> urls = new ArrayList<>();
            urls.add(row.getClassesDir().toUri().toURL());
            for (Path jar : moduleJars(row.getModuleDir())) {
                urls.add(jar.toUri().toURL());
                log.debug("Module {} jar: {}", row.getId(), jar);
            }

            List<String> classes = new ArrayList<>();
            scanClassesDir(row.getClassesDir().toFile(), "", classes);
            if (classes.isEmpty()) {
                log.error("Module {} skipped: no classes in {} (is the module built?)",
                        row.getId(), row.getClassesDir());
                return List.of();
            }

            List<String> provided = providedSubapps(row, classes);
            if (provided.isEmpty()) {
                log.warn("Module {} provides no subapps", row.getId());
            }

            for (URL url : urls) {
                moduleLoader.add(url);
            }
            for (String className : classes) {
                moduleClasses.add(className);
                moduleDirByClass.put(className, row.getModuleDir());
            }
            for (String className : provided) {
                if (!subappClasses.contains(className)) {
                    subappClasses.add(className);
                }
            }
            loadedDirs.add(key(row));

            // Library code reflecting on module classes resolves through this; set only once a
            // module has actually been loaded, so an application without modules is unaffected.
            Thread.currentThread().setContextClassLoader(moduleLoader);

            log.info("Module {} loaded: {} classes, {} subapps, dir {}",
                    row.getId(), classes.size(), provided.size(), row.getModuleDir());
            return provided;

        } catch (Throwable t) {
            log.error("Module {} not loaded: {}", row.getId(), row.getModuleDir(), t);
            return List.of();
        }
    }

    /**
     * Resolve a class name, module classes included. Parent-first, so application classes resolve
     * exactly as they would without modules.
     */
    public static Class<?> loadClass(String className) throws ClassNotFoundException {
        if (moduleLoader == null) {
            return Class.forName(className);
        }
        return Class.forName(className, true, moduleLoader);
    }

    /**
     * The directory of the module that provided this object's class, or null when the class came
     * from the application itself.
     */
    public static Path getModuleDir(Object object) {
        if (object == null) return null;
        return moduleDirByClass.get(object.getClass().getName());
    }

    public static void save() {
        AppCfgJson.save(modules, ModuleRowCfg.class);
    }

    /**
     * A row for a module directory the user just picked. Id and description come from the module's
     * manifest when it has one, the directory name otherwise; classes are expected in {@code out}.
     */
    public static ModuleRowCfg describe(Path moduleDir) {
        ModuleRowCfg row = new ModuleRowCfg(moduleDir.getFileName().toString());
        row.setModuleDir(moduleDir);
        row.setClassesDir(moduleDir.resolve("out"));
        row.setEnabled(true);

        Path manifest = moduleDir.resolve("module.json");
        if (Files.exists(manifest)) {
            try {
                JsonNode root = JSON.readTree(manifest.toFile());
                if (root.has("id")) row.setId(root.get("id").asText());
                if (root.has("description")) row.setDescription(root.get("description").asText());
            } catch (Exception e) {
                log.error("Cannot read module manifest {}", manifest, e);
            }
        }
        return row;
    }

    // =========================================================================
    // Internals
    // =========================================================================

    private static boolean isUsable(ModuleRowCfg row) {
        if (row.getModuleDir() == null || !Files.isDirectory(row.getModuleDir())) {
            log.error("Module {} skipped: module directory missing: {}", row.getId(), row.getModuleDir());
            return false;
        }
        if (row.getClassesDir() == null || !Files.isDirectory(row.getClassesDir())) {
            log.error("Module {} skipped: classes directory missing: {} (is the module built?)",
                    row.getId(), row.getClassesDir());
            return false;
        }
        return true;
    }

    private static List<Path> moduleJars(Path moduleDir) {
        Path lib = moduleDir.resolve("lib");
        if (!Files.isDirectory(lib)) return List.of();
        try (var stream = Files.list(lib)) {
            return stream.filter(p -> p.getFileName().toString().endsWith(".jar")).sorted().toList();
        } catch (Exception e) {
            log.error("Cannot list module jars in {}", lib, e);
            return List.of();
        }
    }

    /** The manifest's list, plus anything matching the convention the application itself uses. */
    private static List<String> providedSubapps(ModuleRowCfg row, List<String> classes) {
        List<String> provided = new ArrayList<>(readManifestSubapps(row));
        for (String className : classes) {
            if (className.startsWith(SUBAPP_PACKAGE) && className.endsWith(SUBAPP_SUFFIX)
                    && !provided.contains(className)) {
                provided.add(className);
            }
        }
        return provided;
    }

    /** Class names a module provides, for discovery and for the per-class logging levels. */
    private static void scanClassesDir(File dir, String packagePrefix, List<String> classes) {
        File[] files = dir.listFiles();
        if (files == null) return;

        for (File file : files) {
            if (file.isDirectory()) {
                String prefix = packagePrefix.isEmpty() ? file.getName() : packagePrefix + "." + file.getName();
                scanClassesDir(file, prefix, classes);
            } else if (file.getName().endsWith(".class") && !file.getName().contains("$")) {
                String name = file.getName().replace(".class", "");
                String className = packagePrefix.isEmpty() ? name : packagePrefix + "." + name;
                if (className.startsWith("com.sodol.")) {
                    classes.add(className);
                }
            }
        }
    }

    /** Subapp classes from {@code <moduleDir>/module.json}; empty when the module ships no manifest. */
    private static List<String> readManifestSubapps(ModuleRowCfg row) {
        Path manifest = row.getModuleDir().resolve("module.json");
        if (!Files.exists(manifest)) {
            log.debug("Module {} has no module.json, relying on the naming convention", row.getId());
            return List.of();
        }
        try {
            JsonNode root = JSON.readTree(manifest.toFile());
            if (row.getDescription().isEmpty() && root.has("description")) {
                row.setDescription(root.get("description").asText());
            }
            JsonNode subapps = root.get("subapps");
            if (subapps == null || !subapps.isArray()) return List.of();
            List<String> names = new ArrayList<>();
            for (JsonNode node : subapps) {
                names.add(node.asText());
            }
            return names;
        } catch (Exception e) {
            log.error("Cannot read module manifest {}", manifest, e);
            return List.of();
        }
    }
}
