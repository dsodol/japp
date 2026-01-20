package com.sodol.dscw.subapps.defaultsubapp.snippets;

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
 * Handles persistence of snippets to JSON file using Jackson.
 * File location: this.getApp().getCloudStoragePath()/snippets.json
 */
public class SnippetStore {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final App app;

    public App getApp() {
        return app;
    }

    private final Path snippetsFile;
    private final ObjectMapper mapper;

    public SnippetStore(App app) {
        this.app = app;
        snippetsFile = this.getApp().getCloudStoragePath().resolve("ds_snippets.json");
        log.info("Snippets file path: {}", snippetsFile);

        mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.enable(SerializationFeature.INDENT_OUTPUT);
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    /**
     * Load snippets from file.
     * @return List of snippets (empty if file doesn't exist or has errors)
     */
    public List<Snippet> load() {
        if (!Files.exists(snippetsFile)) {
            log.info("Snippets file does not exist: {}", snippetsFile);
            return new ArrayList<>();
        }

        try {
            List<Snippet> snippets = mapper.readValue(
                snippetsFile.toFile(),
                new TypeReference<List<Snippet>>() {}
            );
            log.info("Loaded {} snippets from {}", snippets.size(), snippetsFile);
            return snippets;
        } catch (IOException e) {
            log.error("Failed to load snippets: {}", e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    /**
     * Save snippets to file.
     */
    public void save(List<Snippet> snippets) {
        try {
            Files.createDirectories(snippetsFile.getParent());
            mapper.writeValue(snippetsFile.toFile(), snippets);
            log.trace("Saved {} snippets to {}", snippets.size(), snippetsFile);
        } catch (IOException e) {
            log.error("Failed to save snippets: {}", e.getMessage(), e);
        }
    }

    /**
     * Import snippets from a file.
     * @param importFile Path to the file to import
     * @return List of imported snippets (empty on error)
     */
    public List<Snippet> importFrom(Path importFile) {
        try {
            List<Snippet> imported = mapper.readValue(
                importFile.toFile(),
                new TypeReference<List<Snippet>>() {}
            );
            log.info("Imported {} snippets from {}", imported.size(), importFile);
            return imported;
        } catch (IOException e) {
            log.error("Failed to import snippets from {}: {}", importFile, e.getMessage(), e);
            return new ArrayList<>();
        }
    }
}
