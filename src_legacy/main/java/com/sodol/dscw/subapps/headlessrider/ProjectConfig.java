package com.sodol.dscw.subapps.headlessrider;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.nio.file.Path;
import java.util.UUID;

/**
 * Configuration for a HeadlessRider project.
 * Stores per-project settings including prompts.
 *
 * Note: pathString is used for JSON serialization (Jackson can't handle Path).
 * Use path() accessor for the Path object.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ProjectConfig(
    String id,           // UUID for identification
    @JsonProperty("path") String pathString,   // Project directory as String (for JSON)
    String name,         // Display name (defaults to folder name)
    String systemPrompt, // Passed to claude -p --system-prompt
    String initialPrompt // Sent after startup
) {
    /**
     * Get project path as Path object.
     */
    @JsonIgnore
    public Path path() {
        if (pathString == null) {
            return null;
        }
        // Handle URI format (file:///...) from older saves
        if (pathString.startsWith("file:")) {
            try {
                return Path.of(java.net.URI.create(pathString));
            } catch (Exception e) {
                // Fall through to plain path
            }
        }
        return Path.of(pathString);
    }

    /**
     * Create a new ProjectConfig with generated ID.
     */
    public static ProjectConfig create(Path path, String name, String systemPrompt, String initialPrompt) {
        String pathStr = path.toAbsolutePath().normalize().toString();
        return new ProjectConfig(
            UUID.randomUUID().toString(),
            pathStr,
            name != null && !name.isBlank() ? name : path.getFileName().toString(),
            systemPrompt != null ? systemPrompt : "",
            initialPrompt != null ? initialPrompt : ""
        );
    }

    /**
     * Create a copy with updated values.
     */
    public ProjectConfig withName(String newName) {
        return new ProjectConfig(id, pathString, newName, systemPrompt, initialPrompt);
    }

    public ProjectConfig withSystemPrompt(String newSystemPrompt) {
        return new ProjectConfig(id, pathString, name, newSystemPrompt, initialPrompt);
    }

    public ProjectConfig withInitialPrompt(String newInitialPrompt) {
        return new ProjectConfig(id, pathString, name, systemPrompt, newInitialPrompt);
    }

    public ProjectConfig withPath(Path newPath) {
        return new ProjectConfig(id, newPath.toAbsolutePath().normalize().toString(), name, systemPrompt, initialPrompt);
    }

    /**
     * Get display name (name or folder name).
     */
    @JsonIgnore
    public String getDisplayName() {
        return name != null && !name.isBlank() ? name : path().getFileName().toString();
    }
}
