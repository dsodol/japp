package com.sodol.japp.cli_util_apps.test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.shared.FileSet;
import com.sodol.japp.shared.FileSetStore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Non-UI regression checks for shared sets, old-session imports and agent instructions. */
public class FileSetChecks {
    private static final ObjectMapper mapper = new ObjectMapper();
    private static int checks;

    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !args[0].equals("--wd")) {
            throw new IllegalArgumentException("Usage: FileSetChecks --wd <working-directory>");
        }
        Path directory = Files.createTempDirectory(Path.of(args[1]), ".file-set-checks-");
        try {
            checkRendering();
            checkSharedPersistence(directory.resolve("shared.json"));
            checkDialogMerge(directory.resolve("merge.json"));
            checkAgentMigration(directory.resolve("agents.json"));
            checkWebMigration(directory.resolve("web.json"));
            checkInterruptedMigration(directory.resolve("retry.json"));
            checkFailedLibrarySave(directory.resolve("failure.json"));
            checkChatFiles(directory.resolve("chat.json"));
            checkFastTrack(directory.resolve("fast.json"));
            System.out.println("FileSetChecks: " + checks + " checks passed");
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static FileSet example() {
        FileSet set = new FileSet("Design");
        set.setPrefixToStrip("C:\\work\\design");
        set.setReplacement("/Design");
        set.setLineTemplate("re-read from Dropbox {path}");
        set.addPath("C:\\work\\design\\spec.md");
        return set;
    }

    private static void checkRendering() {
        FileSet set = example();
        JsonNode before = set.saveToNode().deepCopy();
        String path = set.getFiles().get(0).getPath();
        equal("re-read from Dropbox /Design\\spec.md", set.renderReReadLine(path, true),
                "Web chats use the configured path and wording");
        equal("re-read C:\\work\\design\\spec.md", set.renderReReadLine(path, false),
                "Agents ignore both the path transformation and the Dropbox template");
        equal(before, set.saveToNode(), "Agent rendering preserves shared configuration");
        set.setLineTemplate("inspect");
        equal("inspect /Design\\spec.md", set.renderReReadLine(path, true),
                "Templates without a placeholder still include the path");
        equal("re-read " + path, set.renderReReadLine(path, false),
                "Agents also ignore templates without a placeholder");
    }

    private static void checkSharedPersistence(Path file) throws Exception {
        FileSetStore web = new FileSetStore(file);
        FileSetStore agent = new FileSetStore(file);
        FileSet set = example();
        web.save(new ArrayList<>(List.of(set)));
        web.saveChosenIds("web:one", List.of(set.getId()));
        agent.saveChosenIds("agent:two", List.of(set.getId(), set.getId()));
        equal(List.of(set.getId()), web.loadChosenIds("web:one"), "Another selection does not overwrite this chat");
        equal(List.of(set.getId()), agent.loadChosenIds("agent:two"), "Repeated set IDs are deduplicated");
        List<FileSet> edited = agent.load();
        edited.get(0).addPath("C:\\work\\design\\extra.md");
        edited.get(0).setName("Updated design");
        agent.save(edited);
        equal("Updated design", web.load().get(0).getName(), "Edits are visible through another store instance");
        equal(2, web.load().get(0).getFiles().size(), "Both readers see the shared file membership");
        equal(set.getPrefixToStrip(), web.load().get(0).getPrefixToStrip(), "File edits retain path transformation");
        equal(set.getLineTemplate(), web.load().get(0).getLineTemplate(), "File edits retain web wording");
        agent.saveChosenIds("agent:two", List.of());
        equal(1, web.load().size(), "Detaching a set does not delete it");
        equal(List.of(set.getId()), web.loadChosenIds("web:one"), "Detaching does not change another chat");
        JsonNode selections = mapper.readTree(
                file.resolveSibling(file.getFileName() + ".selections.json").toFile());
        for (JsonNode row : selections) {
            equal(4, row.size(), "A chat selection stores only identity, references, its own files and fast track");
            equal(0, row.path("localFiles").size(), "Choosing sets adds no files of the chat's own");
            equal(0, row.path("fastTrack").size(), "Choosing sets adds nothing to fast track");
            for (JsonNode ref : row.path("chosenSets")) {
                equal(1, ref.size(), "Each reference contains only its set ID");
                check(ref.has("setId"), "Reference has setId");
            }
        }
        agent.save(new ArrayList<>());
        equal(0, web.load().size(), "Deleting a shared set is visible to the other reader");
    }

    private static void checkDialogMerge(Path file) {
        FileSetStore store = new FileSetStore(file);
        FileSet first = example();
        FileSet other = new FileSet("Other");
        other.addPath("C:\\other.md");
        store.save(new ArrayList<>(List.of(first, other)));
        List<FileSet> baseline = store.load();
        List<FileSet> dialog = store.load();
        find(dialog, first.getId()).setName("Edited in dialog");

        List<FileSet> elsewhere = store.load();
        find(elsewhere, other.getId()).addPath("C:\\other-new.md");
        FileSet migrated = new FileSet("Imported during dialog");
        migrated.addPath("C:\\imported.md");
        elsewhere.add(migrated);
        store.save(elsewhere);
        store.saveChanges(baseline, dialog);
        equal(3, store.load().size(), "Dialog preserves sets added by another frame");
        equal(2, find(store.load(), other.getId()).getFiles().size(),
                "Dialog preserves edits to untouched sets");
        equal("Edited in dialog", find(store.load(), first.getId()).getName(),
                "Dialog applies its changed set");

        baseline = store.load();
        dialog = store.load();
        find(dialog, first.getId()).setName("Conflicting edit");
        elsewhere = store.load();
        find(elsewhere, first.getId()).addPath("C:\\concurrent.md");
        store.save(elsewhere);
        boolean conflict = false;
        try {
            store.saveChanges(baseline, dialog);
        } catch (IllegalStateException expected) {
            conflict = true;
        }
        check(conflict, "Concurrent edits to the same set are reported");
        equal("Edited in dialog", find(store.load(), first.getId()).getName(),
                "A conflicting save does not overwrite the shared set");
        check(find(store.load(), first.getId()).containsPath("C:\\concurrent.md"),
                "Concurrent membership change survives a conflicting save");

        baseline = store.load();
        dialog = store.load();
        dialog.removeIf(set -> set.getId().equals(other.getId()));
        store.saveChanges(baseline, dialog);
        equal(2, store.load().size(), "Dialog deletion removes only the intended set");
        check(store.load().stream().anyMatch(set -> set.getId().equals(migrated.getId())),
                "Dialog deletion preserves a set imported by another frame");
    }

    private static void checkAgentMigration(Path file) {
        FileSetStore store = new FileSetStore(file);
        FileSet existing = example();
        store.save(new ArrayList<>(List.of(existing)));
        ArrayNode old = mapper.createArrayNode().add("C:\\project\\One.java")
                .add("c:\\project\\one.java").add("C:\\project\\Two.java");
        store.initializeSelection("cc:old", "Old CC chat files", old);
        equal(2, store.load().size(), "Import retains the existing shared library");
        String importedId = store.loadChosenIds("cc:old").get(0);
        FileSet imported = find(store.load(), importedId);
        equal("Old CC chat files", imported.getName(), "Imported flat list has a useful set name");
        equal(2, imported.getFiles().size(), "Import deduplicates Windows paths");
        store.initializeSelection("cc:old", "Renamed chat", old);
        equal(2, store.load().size(), "Reopening an old session does not create duplicate sets");
        store.saveChosenIds("cc:old", List.of());
        store.initializeSelection("cc:old", "Old CC chat files", old);
        equal(List.of(), store.loadChosenIds("cc:old"), "Explicitly detached sets stay detached after reopening");
        equal(2, store.load().size(), "Detaching leaves the shared set reusable");
        store.initializeSelection("codex:new", "New Codex chat files", null);
        equal(List.of(), store.loadChosenIds("codex:new"), "A new chat begins with no selected sets");
        equal(2, store.load().size(), "A new empty chat does not create an empty library entry");
    }

    private static void checkWebMigration(Path file) {
        FileSetStore store = new FileSetStore(file);
        FileSet shared = new FileSet("Already shared");
        shared.addPath("C:\\shared.md");
        store.save(new ArrayList<>(List.of(shared)));
        FileSet local = example();
        ObjectNode old = mapper.createObjectNode();
        old.set("localSet", local.saveToNode());
        old.putArray("trackedFiles").addObject().put("path", "C:\\work\\design\\legacy.md");
        old.putArray("chosenSets").addObject().put("setId", shared.getId());
        store.initializeSelection("web:old", "Old web chat files", old);
        List<String> ids = store.loadChosenIds("web:old");
        equal(2, ids.size(), "Web import retains chosen references and adds the former local set");
        equal(shared.getId(), ids.get(1), "Existing shared set is still referenced by its original ID");
        FileSet imported = find(store.load(), ids.get(0));
        equal("Design", imported.getName(), "Named local set keeps its name");
        equal(2, imported.getFiles().size(), "Old flat web entries merge with the local set");
        equal(local.getPrefixToStrip(), imported.getPrefixToStrip(), "Web import retains prefix");
        equal(local.getReplacement(), imported.getReplacement(), "Web import retains replacement");
        equal(local.getLineTemplate(), imported.getLineTemplate(), "Web import retains instruction template");
        store.initializeSelection("web:old", "Other name", old);
        equal(2, store.load().size(), "Repeated web import does not duplicate sets");
        store.initializeSelection("agent:reader", "Agent files", null);
        store.saveChosenIds("agent:reader", List.of(imported.getId()));
        equal("re-read C:\\work\\design\\spec.md",
                find(store.load(), store.loadChosenIds("agent:reader").get(0))
                        .renderReReadLine("C:\\work\\design\\spec.md", false),
                "An agent can use an imported web set with original paths");
    }

    private static void checkInterruptedMigration(Path file) {
        FileSetStore failing = new FileSetStore(file) {
            @Override
            public void saveChosenIds(String key, List<String> ids) {
                throw new IllegalStateException("Simulated selection write failure");
            }
        };
        ArrayNode old = mapper.createArrayNode().add("C:\\old.md");
        boolean failed = false;
        try {
            failing.initializeSelection("cc:retry", "Retry files", old);
        } catch (IllegalStateException expected) {
            failed = true;
        }
        check(failed, "Selection save failure is reported");
        FileSetStore retry = new FileSetStore(file);
        equal(1, retry.load().size(), "The library was saved before the selection failed");
        check(retry.loadChosenIds("cc:retry") == null, "A failed selection save is not marked complete");
        List<FileSet> updated = retry.load();
        String originalId = updated.get(0).getId();
        updated.get(0).addPath("C:\\added-elsewhere.md");
        retry.save(updated);
        retry.initializeSelection("cc:retry", "Retry files", old);
        equal(1, retry.load().size(), "Retry reuses the already migrated set");
        equal(List.of(originalId), retry.loadChosenIds("cc:retry"), "Retry references the same set");
        equal(2, retry.load().get(0).getFiles().size(), "Retry preserves edits made after the first library write");
    }

    private static void checkFailedLibrarySave(Path file) {
        FileSetStore failing = new FileSetStore(file) {
            @Override
            public void save(List<FileSet> sets) {
                throw new IllegalStateException("Simulated library write failure");
            }
        };
        boolean failed = false;
        try {
            failing.initializeSelection("cc:failure", "Failure files",
                    mapper.createArrayNode().add("C:\\keep.md"));
        } catch (IllegalStateException expected) {
            failed = true;
        }
        check(failed, "Library save failure is reported");
        check(failing.loadChosenIds("cc:failure") == null, "Failed library write leaves import retryable");
        check(!Files.exists(file), "Failed import does not claim to have saved the set");
    }

    private static void checkChatFiles(Path file) {
        FileSetStore store = new FileSetStore(file);
        boolean refused = false;
        try {
            store.addLocalFiles("ucai:none", List.of("C:\\early.md"));
        } catch (IllegalStateException expected) {
            refused = true;
        }
        check(refused, "Chat files are refused before the chat is initialized, which would skip its import");
        check(store.loadChosenIds("ucai:none") == null, "A refused add does not mark the chat initialized");

        FileSet shared = example();
        store.save(new ArrayList<>(List.of(shared)));
        store.initializeSelection("ucai:one", "One files", null);
        store.initializeSelection("ucai:two", "Two files", null);
        equal(List.of(), store.loadLocalFiles("ucai:one"), "A new chat has no files of its own");
        store.addLocalFiles("ucai:one", List.of("C:\\b\\Two.java", "C:\\a\\One.java", "c:\\a\\one.java", " "));
        equal(List.of("C:\\a\\One.java", "C:\\b\\Two.java"), store.loadLocalFiles("ucai:one"),
                "Chat files are sorted, deduplicated ignoring case and skip blanks");
        store.addLocalFiles("ucai:one", List.of("C:\\B\\TWO.JAVA"));
        equal(2, store.loadLocalFiles("ucai:one").size(), "Adding a file the chat already has changes nothing");
        equal(List.of(), store.loadLocalFiles("ucai:two"), "One chat's files do not appear in another chat");
        equal(1, store.load().size(), "Chat files never create a shared set");
        equal(1, store.load().get(0).getFiles().size(), "Chat files never enter a shared set");

        store.saveChosenIds("ucai:one", List.of(shared.getId()));
        equal(List.of(shared.getId()), store.loadChosenIds("ucai:one"), "Sets can be chosen beside chat files");
        equal(2, store.loadLocalFiles("ucai:one").size(), "Choosing sets keeps the chat's own files");
        store.saveChosenIds("ucai:one", List.of());
        equal(2, store.loadLocalFiles("ucai:one").size(), "Detaching every set keeps the chat's own files");
        store.initializeSelection("ucai:one", "One files", null);
        equal(2, store.loadLocalFiles("ucai:one").size(), "Reopening the chat keeps its own files");

        store.removeLocalFiles("ucai:one", List.of("c:\\A\\one.JAVA"));
        equal(List.of("C:\\b\\Two.java"), store.loadLocalFiles("ucai:one"), "Removal matches Windows paths ignoring case");
        equal(List.of(), store.loadLocalFiles("ucai:two"), "Removal does not touch another chat");
    }

    private static void checkFastTrack(Path file) {
        FileSetStore store = new FileSetStore(file);
        boolean refused = false;
        try {
            store.addFastTrack("ucai:none", List.of("C:\\early.md"));
        } catch (IllegalStateException expected) {
            refused = true;
        }
        check(refused, "Fast track is refused before the chat is initialized");

        FileSet shared = example();
        store.save(new ArrayList<>(List.of(shared)));
        store.initializeSelection("ucai:one", "One files", null);
        store.initializeSelection("ucai:two", "Two files", null);
        store.addLocalFiles("ucai:one", List.of("C:\\own.md"));
        store.saveChosenIds("ucai:one", List.of(shared.getId()));
        equal(List.of(), store.loadFastTrack("ucai:one"), "Fast track starts empty");
        store.addFastTrack("ucai:one", List.of("C:\\work\\design\\spec.md", "C:\\own.md", "c:\\OWN.md"));
        equal(List.of("C:\\own.md", "C:\\work\\design\\spec.md"), store.loadFastTrack("ucai:one"),
                "Fast track is sorted and deduplicated ignoring case");
        equal(List.of(), store.loadFastTrack("ucai:two"), "One chat's fast track does not appear in another");
        equal(List.of("C:\\own.md"), store.loadLocalFiles("ucai:one"), "Fast track does not add chat files");
        equal(1, store.load().get(0).getFiles().size(), "Fast track does not change a shared set");

        store.saveChosenIds("ucai:one", List.of());
        equal(2, store.loadFastTrack("ucai:one").size(), "Detaching sets keeps fast track");
        store.removeLocalFiles("ucai:one", List.of("C:\\own.md"));
        equal(2, store.loadFastTrack("ucai:one").size(), "Untracking a file leaves it on fast track");
        store.addLocalFiles("ucai:one", List.of("C:\\again.md"));
        equal(2, store.loadFastTrack("ucai:one").size(), "Adding chat files keeps fast track");

        store.removeFastTrack("ucai:one", List.of("c:\\OWN.MD"));
        equal(List.of("C:\\work\\design\\spec.md"), store.loadFastTrack("ucai:one"), "Fast track removal ignores case");
        equal(List.of("C:\\again.md"), store.loadLocalFiles("ucai:one"), "Fast track removal leaves chat files alone");
    }

    private static FileSet find(List<FileSet> sets, String id) {
        return sets.stream().filter(s -> s.getId().equals(id)).findFirst().orElseThrow();
    }

    private static void equal(Object expected, Object actual, String message) {
        check(java.util.Objects.equals(expected, actual), message + ": expected " + expected + ", got " + actual);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        checks++;
    }
}
