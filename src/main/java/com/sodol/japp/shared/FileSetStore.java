package com.sodol.japp.shared;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.cfg.AppCfgJson;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

/**
 * The shared file-set library and each chat's selected set IDs.
 * Set contents live only in file_sets.json, including files migrated from old frame settings.
 * Selections live beside it in file_sets.json.selections.json and contain references only.
 */
public class FileSetStore {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Path fileSetsFile;
    private final Path selectionsFile;

    public FileSetStore(App app) {
        this(app, "file_sets.json");
    }

    public FileSetStore(App app, String fileName) {
        this(Path.of(app.getCloudStoragePath()).resolve(fileName));
    }

    public FileSetStore(Path fileSetsFile) {
        this.fileSetsFile = fileSetsFile.toAbsolutePath().normalize();
        this.selectionsFile = this.fileSetsFile.resolveSibling(this.fileSetsFile.getFileName() + ".selections.json");
    }

    public Path getFile() {
        return fileSetsFile;
    }

    /** Read fresh copies so edits made through another frame are visible. */
    public List<FileSet> load() {
        List<FileSet> sets = new ArrayList<>();
        AppCfgJson.load(sets, FileSet.class, fileSetsFile);
        return sets;
    }

    public void save(List<FileSet> sets) {
        AppCfgJson.save(sets, FileSet.class, fileSetsFile);
        log.debug("Saved {} shared file sets to {}", sets.size(), fileSetsFile);
    }

    /**
     * Apply a dialog's edits to the latest library. Other frames can add sets while a dialog is
     * open (for example when an old agent session finishes loading), so saving its whole snapshot
     * would lose those additions. Concurrent changes to the same set are reported before writing.
     */
    public void saveChanges(List<FileSet> before, List<FileSet> edited) {
        synchronized (FileSetStore.class) {
            List<FileSet> latest = load();
            for (FileSet original : before) {
                FileSet replacement = find(edited, original.getId());
                if (sameContent(original, replacement)) continue;
                FileSet current = find(latest, original.getId());
                if (!sameContent(current, original) && !sameContent(current, replacement)) {
                    throw new IllegalStateException("Set \"" + original.getDisplayName()
                            + "\" changed elsewhere. Reopen File sets to use the latest version.");
                }
                latest.removeIf(set -> set.getId().equals(original.getId()));
                if (replacement != null) latest.add(replacement);
            }
            for (FileSet added : edited) {
                if (find(before, added.getId()) != null) continue;
                FileSet current = find(latest, added.getId());
                if (current != null && !sameContent(current, added)) {
                    throw new IllegalStateException("Set \"" + added.getDisplayName() + "\" already exists.");
                }
                if (current == null) latest.add(added);
            }
            save(latest);
        }
    }

    private static FileSet find(List<FileSet> sets, String id) {
        for (FileSet set : sets) {
            if (set.getId().equals(id)) return set;
        }
        return null;
    }

    private static boolean sameContent(FileSet a, FileSet b) {
        if (a == null || b == null) return a == b;
        return a.saveToNode().equals(b.saveToNode());
    }

    /** Null means the chat has not yet been migrated; an empty list is an intentional selection. */
    public List<String> loadChosenIds(String frameKey) {
        for (Selection selection : loadSelections()) {
            if (selection.frameKey.equals(frameKey)) {
                List<String> ids = new ArrayList<>();
                for (FileSetRefCfg ref : selection.chosenSets) ids.add(ref.getSetId());
                return ids;
            }
        }
        return null;
    }

    /** Merge this chat's references with the latest selections of the other chats. */
    public void saveChosenIds(String frameKey, List<String> ids) {
        synchronized (FileSetStore.class) {
            List<Selection> selections = loadSelections();
            selections.removeIf(s -> s.frameKey.equals(frameKey));
            Selection selection = new Selection();
            selection.frameKey = frameKey;
            for (String id : new LinkedHashSet<>(ids)) {
                if (id != null && !id.isBlank()) selection.chosenSets.add(new FileSetRefCfg(id));
            }
            selections.add(selection);
            AppCfgJson.save(selections, Selection.class, selectionsFile);
        }
    }

    private List<Selection> loadSelections() {
        List<Selection> selections = new ArrayList<>();
        AppCfgJson.load(selections, Selection.class, selectionsFile);
        return selections;
    }

    /**
     * Import either a web frame's old settings or an agent's old string array once.
     * Save the shared set before the references. A deterministic migration ID makes retrying
     * safe if writing the references fails after the library was already saved.
     */
    public void initializeSelection(String frameKey, String defaultName, JsonNode legacy) {
        if (frameKey == null || frameKey.isBlank()) {
            throw new IllegalArgumentException("Tracked files require a frame key");
        }
        synchronized (FileSetStore.class) {
            if (loadChosenIds(frameKey) != null) return;

            FileSet imported = new FileSet(defaultName);
            List<String> ids = new ArrayList<>();
            if (legacy != null && legacy.isObject()) {
                JsonNode local = legacy.path("localSet");
                if (local.isObject()) imported.loadFromNode(local, null);
                JsonNode chosen = legacy.path("chosenSets");
                if (chosen.isArray()) {
                    for (JsonNode ref : chosen) {
                        String id = ref.isTextual() ? ref.asText() : ref.path("setId").asText("");
                        if (!id.isBlank() && !ids.contains(id)) ids.add(id);
                    }
                }
            }
            JsonNode files = legacy == null ? null
                    : legacy.isArray() ? legacy : legacy.path("trackedFiles");
            if (files != null && files.isArray()) {
                for (JsonNode file : files) {
                    imported.addPath(file.isTextual() ? file.asText() : file.path("path").asText(""));
                }
            }

            if (!imported.getFiles().isEmpty()) {
                if (imported.getName().isBlank()) imported.setName(defaultName);
                imported.id = UUID.nameUUIDFromBytes(
                        ("tracked-files:" + frameKey).getBytes(StandardCharsets.UTF_8)).toString();
                List<FileSet> library = load();
                boolean exists = library.stream().anyMatch(s -> s.getId().equals(imported.getId()));
                if (!exists) {
                    library.add(imported);
                    save(library);
                }
                ids.remove(imported.getId());
                ids.add(0, imported.getId());
            }
            saveChosenIds(frameKey, ids);
            log.debug("Initialized file sets for {}: {} chosen sets", frameKey, ids.size());
        }
    }

    /** Persistence row: only a chat identity and references, never copies of set contents. */
    public static class Selection implements DS_Cfg {
        @DS_ORM protected String frameKey = "";
        @DS_ORM(elementClass = FileSetRefCfg.class)
        protected List<FileSetRefCfg> chosenSets = new ArrayList<>();

        public Selection() {
        }
    }
}
