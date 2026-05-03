package com.sodol.japp.shared;

import com.sodol.japp.core.App;
import com.sodol.japp.core.cfg.AppCfgJson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Handles persistence of blurbs to JSON file using ORM.
 * File location: {cloudStoragePath}/{fileName} — defaults to blurbs.json for the
 * shared store; callers may pass an alternate file name to keep their blurbs
 * separate from the shared pool.
 */
public class BlurbStore {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Path blurbsFile;

    public BlurbStore(App app) {
        this(app, "blurbs.json");
    }

    public BlurbStore(App app, String fileName) {
        blurbsFile = Path.of(app.getCloudStoragePath()).resolve(fileName);
        log.info("Blurbs file path: {}", blurbsFile);
    }

    /**
     * Load blurbs from file.
     * @return List of blurbs (empty if file doesn't exist or has errors)
     */
    public List<Blurb> load() {
        List<Blurb> list = new ArrayList<>();
        AppCfgJson.load(list, Blurb.class, blurbsFile);
        log.info("Loaded {} blurbs from {}", list.size(), blurbsFile);
        return list;
    }

    /**
     * Save blurbs to file.
     */
    public void save(List<Blurb> blurbs) {
        AppCfgJson.save(blurbs, Blurb.class, blurbsFile);
        log.trace("Saved {} blurbs to {}", blurbs.size(), blurbsFile);
    }
}
