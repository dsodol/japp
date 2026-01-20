package com.sodol.dscw.subapps.headlessrider;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.sodol.dscw.App;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Handles persistence of HeadlessRider project configurations.
 * File location: data_runtime/headless_rider_projects.json (machine-specific, gitignored)
 */
public class ProjectConfigStore {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final App app;

    public App getApp() {
        return app;
    }

    private final Path configFile;
    private final ObjectMapper mapper;
    private List<ProjectConfig> projects;

    public ProjectConfigStore(App app) {
        this.app = app;
        configFile = this.getApp().getWorkingDirectory().resolve("data_runtime/headless_rider_projects.json");
        log.info("Project config file: {}", configFile);

        mapper = new ObjectMapper();
        mapper.enable(SerializationFeature.INDENT_OUTPUT);

        projects = load();
    }

    /**
     * Load projects from file.
     */
    private List<ProjectConfig> load() {
        if (!Files.exists(configFile)) {
            log.info("Project config file does not exist, starting empty");
            return new ArrayList<>();
        }

        try {
            List<ProjectConfig> loaded = mapper.readValue(
                configFile.toFile(),
                new TypeReference<List<ProjectConfig>>() {}
            );
            log.info("Loaded {} projects from {}", loaded.size(), configFile);
            return new ArrayList<>(loaded);
        } catch (IOException e) {
            log.error("Failed to load projects: {}", e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    /**
     * Save projects to file.
     */
    public void save() {
        try {
            Files.createDirectories(configFile.getParent());
            mapper.writeValue(configFile.toFile(), projects);
            log.trace("Saved {} projects to {}", projects.size(), configFile);
        } catch (IOException e) {
            log.error("Failed to save projects: {}", e.getMessage(), e);
        }
    }

    /**
     * Get all projects.
     */
    public List<ProjectConfig> getAll() {
        return new ArrayList<>(projects);
    }

    /**
     * Get project by ID.
     */
    public Optional<ProjectConfig> getById(String id) {
        return projects.stream()
            .filter(p -> p.id().equals(id))
            .findFirst();
    }

    /**
     * Get project by path.
     */
    public Optional<ProjectConfig> getByPath(Path path) {
        Path normalized = path.toAbsolutePath().normalize();
        return projects.stream()
            .filter(p -> p.path().toAbsolutePath().normalize().equals(normalized))
            .findFirst();
    }

    /**
     * Add a new project.
     */
    public void add(ProjectConfig project) {
        projects.add(project);
        save();
        log.info("Added project: {} ({})", project.name(), project.path());
    }

    /**
     * Update an existing project.
     */
    public void update(ProjectConfig project) {
        for (int i = 0; i < projects.size(); i++) {
            if (projects.get(i).id().equals(project.id())) {
                projects.set(i, project);
                save();
                log.info("Updated project: {} ({})", project.name(), project.path());
                return;
            }
        }
        log.warn("Project not found for update: {}", project.id());
    }

    /**
     * Remove a project by ID.
     */
    public void remove(String id) {
        boolean removed = projects.removeIf(p -> p.id().equals(id));
        if (removed) {
            save();
            log.info("Removed project: {}", id);
        }
    }

    /**
     * Move project up in the list.
     */
    public void moveUp(String id) {
        for (int i = 1; i < projects.size(); i++) {
            if (projects.get(i).id().equals(id)) {
                ProjectConfig temp = projects.get(i);
                projects.set(i, projects.get(i - 1));
                projects.set(i - 1, temp);
                save();
                return;
            }
        }
    }

    /**
     * Move project down in the list.
     */
    public void moveDown(String id) {
        for (int i = 0; i < projects.size() - 1; i++) {
            if (projects.get(i).id().equals(id)) {
                ProjectConfig temp = projects.get(i);
                projects.set(i, projects.get(i + 1));
                projects.set(i + 1, temp);
                save();
                return;
            }
        }
    }

    /**
     * Check if store is empty.
     */
    public boolean isEmpty() {
        return projects.isEmpty();
    }

    /**
     * Get count of projects.
     */
    public int size() {
        return projects.size();
    }
}
