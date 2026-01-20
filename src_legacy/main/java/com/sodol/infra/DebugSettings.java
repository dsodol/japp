package com.sodol.infra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Manages debug settings stored in a separate file.
 * This file is read BEFORE logging is initialized, so constructor does not log.
 *
 * File: data/debug_settings.json
 * Format: {"port": 9876, "javaDebugPort": 5005}
 */
public class DebugSettings {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper mapper = new ObjectMapper();

    public static final int DEFAULT_API_PORT = 9876;
    public static final int DEFAULT_JAVA_DEBUG_PORT = 5005;
    private static final String FILENAME = "debug_settings.json";

    private final Path settingsFile;
    private int port = DEFAULT_API_PORT;
    private int javaDebugPort = DEFAULT_JAVA_DEBUG_PORT;

    /**
     * Create debug settings for the given working directory.
     * If the file doesn't exist, creates it with default values.
     * Constructor does not log - called before AppLogger.initialize().
     */
    public DebugSettings(Path workingDirectory) {
        this.settingsFile = workingDirectory.resolve("data").resolve(FILENAME);
        ensureFileExists();
        load();
    }

    /**
     * Ensure the settings file exists. Create with defaults if not.
     * Does not log - called from constructor before logging initialized.
     */
    private void ensureFileExists() {
        if (Files.exists(settingsFile)) {
            return;
        }

        try {
            Files.createDirectories(settingsFile.getParent());
            ObjectNode root = mapper.createObjectNode();
            root.put("port", DEFAULT_API_PORT);
            root.put("javaDebugPort", DEFAULT_JAVA_DEBUG_PORT);
            mapper.writerWithDefaultPrettyPrinter().writeValue(settingsFile.toFile(), root);
        } catch (IOException e) {
            // Cannot log here - logging not initialized yet
            System.err.println("Failed to create debug settings file: " + e.getMessage());
        }
    }

    /**
     * Load settings from file.
     * Does not log - called from constructor before logging initialized.
     */
    private void load() {
        if (!Files.exists(settingsFile)) {
            return;
        }

        try {
            JsonNode root = mapper.readTree(settingsFile.toFile());
            
            JsonNode portNode = root.get("port");
            if (portNode != null && portNode.isInt()) {
                port = portNode.asInt();
            }
            
            JsonNode javaPortNode = root.get("javaDebugPort");
            if (javaPortNode != null && javaPortNode.isInt()) {
                javaDebugPort = javaPortNode.asInt();
            }
        } catch (IOException e) {
            // Cannot log here - logging not initialized yet
            System.err.println("Failed to load debug settings: " + e.getMessage());
            port = DEFAULT_API_PORT;
            javaDebugPort = DEFAULT_JAVA_DEBUG_PORT;
        }
    }

    /**
     * Save current settings to file.
     * Called after logging is initialized, so logging is OK here.
     */
    public void save() {
        try {
            ObjectNode root = mapper.createObjectNode();
            root.put("port", port);
            root.put("javaDebugPort", javaDebugPort);
            mapper.writerWithDefaultPrettyPrinter().writeValue(settingsFile.toFile(), root);
            log.debug("Saved debug settings: port={}, javaDebugPort={}", port, javaDebugPort);
        } catch (IOException e) {
            log.error("Failed to save debug settings: {}", e.getMessage());
        }
    }

    /**
     * Get the debug API port.
     */
    public int getPort() {
        return port;
    }

    /**
     * Set the debug API port.
     * Call save() after to persist.
     */
    public void setPort(int port) {
        this.port = port;
    }

    /**
     * Get the Java debug port (for JDWP).
     */
    public int getJavaDebugPort() {
        return javaDebugPort;
    }

    /**
     * Set the Java debug port.
     * Call save() after to persist.
     */
    public void setJavaDebugPort(int javaDebugPort) {
        this.javaDebugPort = javaDebugPort;
    }
}
