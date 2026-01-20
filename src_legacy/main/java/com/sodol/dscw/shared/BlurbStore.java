package com.sodol.dscw.shared;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.sodol.dscw.App;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Handles persistence of blurbs to JSON file using Jackson.
 * File location: this.getApp().getCloudStoragePath()/blurbs.json
 */
public class BlurbStore {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Path blurbsFile;
    private final ObjectMapper mapper;

    protected final App app;

    public App getApp() {
        return app;
    }

    public BlurbStore(App app) {
        this.app = app;
        blurbsFile = this.getApp().getCloudStoragePath().resolve("blurbs.json");
        log.info("Blurbs file path: {}", blurbsFile);

        mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.enable(SerializationFeature.INDENT_OUTPUT);
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    /**
     * Load blurbs from file.
     * @return List of blurbs (empty if file doesn't exist or has errors)
     */
    public List<Blurb> load() {
        if (!Files.exists(blurbsFile)) {
            log.info("Blurbs file does not exist: {}", blurbsFile);
            return new ArrayList<>();
        }

        try {
            List<Blurb> blurbs = mapper.readValue(
                blurbsFile.toFile(),
                new TypeReference<List<Blurb>>() {}
            );
            log.info("Loaded {} blurbs from {}", blurbs.size(), blurbsFile);
            return blurbs;
        } catch (IOException e) {
            log.error("Failed to load blurbs: {}", e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    /**
     * Save blurbs to file.
     */
    public void save(List<Blurb> blurbs) {
        try {
            Files.createDirectories(blurbsFile.getParent());
            mapper.writeValue(blurbsFile.toFile(), blurbs);
            log.trace("Saved {} blurbs to {}", blurbs.size(), blurbsFile);
        } catch (IOException e) {
            log.error("Failed to save blurbs: {}", e.getMessage(), e);
        }
    }
}
