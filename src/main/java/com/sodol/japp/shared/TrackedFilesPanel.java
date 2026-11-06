package com.sodol.japp.shared;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.japp.core.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Tracked-files tab shared by web chats and agent frames.
 * Owns the library, per-chat references and per-chat files, migration, editing and instruction insertion.
 */
public class TrackedFilesPanel extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    // Directly refresh the other open panels after a library edit; remove entries on disposal.
    private static final List<TrackedFilesPanel> openPanels = new ArrayList<>();

    private final FileSetStore store;
    private final String frameKey;
    private final boolean applyTransform;
    private final Supplier<Text> inputTarget;
    private final Tree tree;
    private List<Path> trackedPaths = List.of();

    /** A tree row: a set (path null) or one of its files. A null setId means this chat's own files. */
    private record Row(String setId, String path) {
        boolean chatOnly() { return setId == null; }
    }

    public TrackedFilesPanel(CTabFolder folder, App app, String frameKey, String defaultSetName,
                             boolean applyTransform, Supplier<Text> inputTarget, JsonNode legacy) {
        super(folder, SWT.NONE);
        this.store = new FileSetStore(app);
        this.frameKey = frameKey;
        this.applyTransform = applyTransform;
        this.inputTarget = inputTarget;
        store.initializeSelection(frameKey, defaultSetName, legacy);

        GridLayout layout = new GridLayout(2, false);
        layout.marginWidth = 8;
        layout.marginHeight = 8;
        setLayout(layout);
        Label hint = new Label(this, SWT.WRAP);
        hint.setText("Add to chat... tracks files in this chat only. Sets are shared; choose them with Sets...");
        GridData hintData = new GridData(SWT.FILL, SWT.TOP, true, false);
        hintData.horizontalSpan = 2;
        hint.setLayoutData(hintData);
        tree = new Tree(this, SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL | SWT.MULTI);
        tree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        tree.addListener(SWT.DefaultSelection, e -> runAction(this::insertSelection));
        Composite buttons = new Composite(this, SWT.NONE);
        buttons.setLayout(new GridLayout(1, true));
        buttons.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));
        button(buttons, "Sets...", "Choose and edit shared sets", this::openSets);
        button(buttons, "Add to chat...", "Add files to this chat only, without any set", this::addChatFiles);
        button(buttons, "Add...", "Add files to the selected shared set", this::addFiles);
        button(buttons, "Remove",
                "Remove files from this chat or from shared sets, or detach selected sets from this chat",
                this::removeSelection);
        button(buttons, "Re-read selected", "Insert instructions for selected files or whole sets",
                this::insertSelection);

        CTabItem tab = new CTabItem(folder, SWT.NONE);
        tab.setText("Tracked files");
        tab.setControl(this);
        Listener revealed = e -> {
            if (folder.getSelection() == tab) runAction(this::refresh);
        };
        folder.addListener(SWT.Selection, revealed);
        openPanels.add(this);
        addListener(SWT.Dispose, e -> {
            openPanels.remove(this);
            if (!folder.isDisposed()) folder.removeListener(SWT.Selection, revealed);
        });
        refreshSharedPanels();
    }

    private void button(Composite parent, String label, String tooltip, Runnable action) {
        Button button = new Button(parent, SWT.PUSH);
        button.setText(label);
        button.setToolTipText(tooltip);
        button.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        button.addListener(SWT.Selection, e -> runAction(action));
    }

    private void runAction(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException failure) {
            log.error("Tracked files action failed for {}", frameKey, failure);
            MessageBox error = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
            error.setText("Tracked files");
            error.setMessage("Could not update tracked files: " + failure.getMessage());
            error.open();
        }
    }

    /** Also called when the host frame becomes visible, picking up edits from other apps. */
    public void refresh() {
        if (isDisposed()) return;
        List<Row> selected = selectedRows();
        Set<String> collapsed = new HashSet<>();
        for (TreeItem item : tree.getItems()) {
            if (!item.getExpanded()) collapsed.add(((Row) item.getData()).setId());
        }
        List<FileSet> library = store.load();
        List<String> ids = store.loadChosenIds(frameKey);
        List<String> chatFiles = store.loadLocalFiles(frameKey);
        Set<Path> paths = new LinkedHashSet<>();
        for (String file : chatFiles) {
            try {
                paths.add(Path.of(file));
            } catch (java.nio.file.InvalidPathException ex) {
                log.warn("Invalid tracked file path: {}", file, ex);
            }
        }
        if (ids != null) {
            for (FileSet set : library) {
                if (!ids.contains(set.getId())) continue;
                for (TrackedFileCfg file : set.getFiles()) {
                    try {
                        paths.add(Path.of(file.getPath()));
                    } catch (java.nio.file.InvalidPathException ex) {
                        log.warn("Invalid tracked file path: {}", file.getPath(), ex);
                    }
                }
            }
        }
        trackedPaths = List.copyOf(paths);
        List<TreeItem> newSelection = new ArrayList<>();
        tree.setRedraw(false);
        try {
            tree.removeAll();
            // Always shown, even when empty, so the chat's own files have a visible place.
            TreeItem chatRoot = new TreeItem(tree, SWT.NONE);
            Row chatRootRow = new Row(null, null);
            chatRoot.setData(chatRootRow);
            chatRoot.setText("This chat only  (" + chatFiles.size() + ")");
            if (selected.contains(chatRootRow)) newSelection.add(chatRoot);
            for (String file : chatFiles) {
                TreeItem child = new TreeItem(chatRoot, SWT.NONE);
                Row row = new Row(null, file);
                child.setData(row);
                child.setText(file);
                if (selected.contains(row)) newSelection.add(child);
            }
            chatRoot.setExpanded(!collapsed.contains(null));
            if (ids == null) return;
            for (String id : ids) {
                FileSet set = findSet(library, id);
                if (set == null) continue;
                set.sortFiles();
                TreeItem root = new TreeItem(tree, SWT.NONE);
                Row rootRow = new Row(id, null);
                root.setData(rootRow);
                root.setText(set.getDisplayName() + "  (" + set.getFiles().size() + ")");
                if (selected.contains(rootRow)) newSelection.add(root);
                for (TrackedFileCfg file : set.getFiles()) {
                    TreeItem child = new TreeItem(root, SWT.NONE);
                    Row row = new Row(id, file.getPath());
                    child.setData(row);
                    child.setText(file.getPath());
                    if (selected.contains(row)) newSelection.add(child);
                }
                root.setExpanded(!collapsed.contains(id));
            }
            tree.setSelection(newSelection.toArray(TreeItem[]::new));
        } finally {
            tree.setRedraw(true);
        }
    }

    /** This chat's own files and the paths in all sets chosen for it, independent of the selected rows. */
    public List<Path> getTrackedPaths() { return trackedPaths; }

    private void refreshSharedPanels() {
        for (TrackedFilesPanel panel : new ArrayList<>(openPanels)) {
            if (!panel.isDisposed() && panel.store.getFile().equals(store.getFile())) panel.refresh();
        }
    }

    private List<Row> selectedRows() {
        List<Row> rows = new ArrayList<>();
        for (TreeItem item : tree.getSelection()) rows.add((Row) item.getData());
        return rows;
    }

    private FileSet findSet(List<FileSet> library, String id) {
        for (FileSet set : library) {
            if (set.getId().equals(id)) return set;
        }
        return null;
    }

    private void openSets() {
        new FileSetsDialog(getShell(), store, frameKey, applyTransform).open();
        // Reload even after Cancel, in case another app edited the library while it was open.
        refreshSharedPanels();
    }

    private void addChatFiles() {
        FileDialog dialog = new FileDialog(getShell(), SWT.OPEN | SWT.MULTI);
        dialog.setText("Add files to this chat only");
        if (dialog.open() == null) return;
        List<String> paths = new ArrayList<>();
        for (String name : dialog.getFileNames()) paths.add(Path.of(dialog.getFilterPath(), name).toString());
        store.addLocalFiles(frameKey, paths);
        refresh();
    }

    private void addFiles() {
        Set<String> selected = new LinkedHashSet<>();
        for (Row row : selectedRows()) {
            if (!row.chatOnly()) selected.add(row.setId());
        }
        // With nothing selected and a single chosen set, that set is the obvious target.
        List<String> setIds = new ArrayList<>();
        for (TreeItem item : tree.getItems()) {
            Row row = (Row) item.getData();
            if (!row.chatOnly()) setIds.add(row.setId());
        }
        if (tree.getSelectionCount() == 0 && setIds.size() == 1) selected.add(setIds.get(0));
        if (selected.size() != 1) {
            openSets();
            return;
        }
        String id = selected.iterator().next();
        FileDialog dialog = new FileDialog(getShell(), SWT.OPEN | SWT.MULTI);
        dialog.setText("Add files to the selected shared set");
        if (dialog.open() == null) return;
        // Read after the dialog returns: another frame/app may have edited this set.
        List<FileSet> library = store.load();
        FileSet set = findSet(library, id);
        if (set != null) {
            for (String name : dialog.getFileNames()) {
                set.addPath(Path.of(dialog.getFilterPath(), name).toString());
            }
            store.save(library);
        }
        refreshSharedPanels();
    }

    private void removeSelection() {
        List<Row> rows = selectedRows();
        if (rows.isEmpty()) return;
        Set<String> detached = new HashSet<>();
        List<String> chatFiles = new ArrayList<>();
        for (Row row : rows) {
            // The "This chat only" node itself is not a set and cannot be detached.
            if (row.chatOnly()) {
                if (row.path() != null) chatFiles.add(row.path());
            } else if (row.path() == null) {
                detached.add(row.setId());
            }
        }
        if (!chatFiles.isEmpty()) store.removeLocalFiles(frameKey, chatFiles);
        List<FileSet> library = store.load();
        boolean changed = false;
        for (Row row : rows) {
            if (row.chatOnly() || row.path() == null || detached.contains(row.setId())) continue;
            FileSet set = findSet(library, row.setId());
            if (set != null && set.containsPath(row.path())) {
                set.removePath(row.path());
                changed = true;
            }
        }
        if (changed) store.save(library);
        if (!detached.isEmpty()) {
            List<String> ids = store.loadChosenIds(frameKey);
            if (ids != null) {
                ids.removeAll(detached);
                store.saveChosenIds(frameKey, ids);
            }
        }
        refreshSharedPanels();
    }

    private void insertSelection() {
        List<FileSet> library = store.load();
        List<String> chatFiles = store.loadLocalFiles(frameKey);
        Set<String> lines = new LinkedHashSet<>();
        for (Row row : selectedRows()) {
            if (row.chatOnly()) {
                // No set, so no custom wording or path rewrite: the plain default instruction.
                for (String file : chatFiles) {
                    if (row.path() == null || file.equalsIgnoreCase(row.path())) {
                        lines.add(FileSet.DEFAULT_LINE_TEMPLATE.replace(FileSet.PATH_PLACEHOLDER, file));
                    }
                }
                continue;
            }
            FileSet set = findSet(library, row.setId());
            if (set == null) continue;
            set.sortFiles();
            if (row.path() == null) {
                for (TrackedFileCfg file : set.getFiles()) {
                    lines.add(set.renderReReadLine(file.getPath(), applyTransform));
                }
            } else if (set.containsPath(row.path())) {
                lines.add(set.renderReReadLine(row.path(), applyTransform));
            }
        }
        insertLines(lines);
    }

    /**
     * Insert re-read instructions for these paths, worded as the tree would word them: the plain
     * default for this chat's own files and for paths no longer tracked, else the first chosen
     * set holding the path. Used by the fast track list so both stay identical.
     */
    public void insertReReadLines(List<String> paths) {
        List<FileSet> library = store.load();
        List<String> chatFiles = store.loadLocalFiles(frameKey);
        List<String> ids = store.loadChosenIds(frameKey);
        Set<String> lines = new LinkedHashSet<>();
        for (String path : paths) {
            FileSet wording = null;
            if (chatFiles.stream().noneMatch(path::equalsIgnoreCase) && ids != null) {
                for (String id : ids) {
                    FileSet set = findSet(library, id);
                    if (set != null && set.containsPath(path)) {
                        wording = set;
                        break;
                    }
                }
            }
            lines.add(wording == null ? FileSet.DEFAULT_LINE_TEMPLATE.replace(FileSet.PATH_PLACEHOLDER, path)
                    : wording.renderReReadLine(path, applyTransform));
        }
        insertLines(lines);
    }

    FileSetStore store() { return store; }
    String frameKey() { return frameKey; }

    private void insertLines(Set<String> lines) {
        Text input = inputTarget.get();
        if (lines.isEmpty() || input == null || input.isDisposed()) return;
        int start = input.getSelection().x;
        boolean atLineStart = start == 0 || input.getText().charAt(start - 1) == '\n';
        input.insert((atLineStart ? "" : "\n") + String.join("\n", lines) + "\n");
        input.setFocus();
    }
}
