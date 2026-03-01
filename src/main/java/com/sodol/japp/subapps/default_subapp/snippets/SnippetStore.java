package com.sodol.japp.subapps.default_subapp.snippets;

import com.sodol.japp.core.App;
import com.sodol.japp.core.cfg.AppCfgJson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Handles persistence of snippets to JSON file using ORM.
 * File location: {cloudStoragePath}/ds_snippets.json
 */
public class SnippetStore {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Path snippetsFile;

    public SnippetStore(App app) {
        snippetsFile = Path.of(app.getCloudStoragePath()).resolve("ds_snippets.json");
        log.info("Snippets file path: {}", snippetsFile);
    }

    public SnippetStore(Path snippetsFile) {
        this.snippetsFile = snippetsFile;
        log.info("Snippets file path: {}", snippetsFile);
    }

    /**
     * Load snippets from file.
     * @return List of snippets (empty if file doesn't exist or has errors)
     */
    public List<Snippet> load() {
        List<Snippet> list = new ArrayList<>();
        AppCfgJson.load(list, Snippet.class, snippetsFile);
        log.info("Loaded {} snippets from {}", list.size(), snippetsFile);
        return list;
    }

    /**
     * Save snippets to file.
     */
    public void save(List<Snippet> snippets) {
        AppCfgJson.save(snippets, Snippet.class, snippetsFile);
        log.trace("Saved {} snippets to {}", snippets.size(), snippetsFile);
    }

    /**
     * Import snippets from a file.
     * @param importFile Path to the file to import
     * @return List of imported snippets (empty on error)
     */
    public List<Snippet> importFrom(Path importFile) {
        List<Snippet> imported = new ArrayList<>();
        AppCfgJson.load(imported, Snippet.class, importFile);
        log.info("Imported {} snippets from {}", imported.size(), importFile);
        return imported;
    }
}
