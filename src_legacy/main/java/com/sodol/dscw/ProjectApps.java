package com.sodol.dscw;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Reads app configuration from data/apps.json.
 * Provides lookup methods for app properties by main class name.
 */
public class ProjectApps {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private static Path workingDirectory;
    private static JsonNode config;

    /**
     * Initialize with the application's working directory.
     * Must be called before any other methods.
     */
    public static void init(Path workingDir) {
        workingDirectory = workingDir;
        log.debug("AppsConfig initialized with working directory: {}", workingDir);
    }

    /**
     * Get icon path for an app by its main class name.
     *
     * @param className Fully qualified class name (e.g., "com.sodol.dscw.DSBaseApp")
     * @return Icon path (e.g., "data/icons/ds_base_app.ico"), or null if not found
     */
    public static String getIconPathForClass(String className) {
        loadConfig();
        if (config == null) return null;

        for (Map.Entry<String, JsonNode> entry : config.properties()) {
            JsonNode appNode = entry.getValue();
            if (appNode.has("mainClass") && className.equals(appNode.get("mainClass").asText())) {
                if (appNode.has("icon")) {
                    return appNode.get("icon").asText();
                }
            }
        }

        log.warn("No icon configured for class: {}", className);
        return null;
    }

    private static void loadConfig() {
        if (config != null) return;

        if (workingDirectory == null) {
            log.warn("AppsConfig.init() not called - cannot load apps.json");
            return;
        }

        Path configPath = workingDirectory.resolve("data/apps.json");
        if (!Files.exists(configPath)) {
            log.warn("apps.json not found at: {}", configPath);
            return;
        }

        try {
            config = JSON.readTree(configPath.toFile());
            log.debug("Loaded apps.json with {} entries", config.size());
        } catch (IOException e) {
            log.error("Failed to load apps.json: {}", e.getMessage());
        }
    }
}
