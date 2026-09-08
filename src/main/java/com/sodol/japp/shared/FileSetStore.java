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
 * Persistence for the permanent file-set library.
 *
 * <p>File location: {cloudStoragePath}/file_sets.json — one pool shared by every web chat frame,
 * the arrangement {@link BlurbStore} already uses for blurbs. A set curated in a Claude frame is
 * therefore available in a ChatGPT frame too.
 *
 * <p>Nothing is cached. The library is read when it is shown and written when it is edited, so a
 * second frame cannot overwrite the first frame's edits from a stale in-memory copy.
 */
public class FileSetStore {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Path fileSetsFile;

    public FileSetStore(App app) {
        this(app, "file_sets.json");
    }

    public FileSetStore(App app, String fileName) {
        fileSetsFile = Path.of(app.getCloudStoragePath()).resolve(fileName);
        log.trace("File sets file path: {}", fileSetsFile);
    }

    /** Load every permanent set. Empty if the file does not exist yet. */
    public List<FileSet> load() {
        List<FileSet> sets = new ArrayList<>();
        AppCfgJson.load(sets, FileSet.class, fileSetsFile);
        log.debug("Loaded {} file sets from {}", sets.size(), fileSetsFile);
        return sets;
    }

    public void save(List<FileSet> sets) {
        AppCfgJson.save(sets, FileSet.class, fileSetsFile);
        log.debug("Saved {} file sets to {}", sets.size(), fileSetsFile);
    }
}
