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
 * Owns the library, per-chat references, migration, editing and instruction insertion.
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

    private record Row(String setId, String path) {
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
        hint.setText("Sets are shared. Choose sets for this chat with Sets...");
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
        button(buttons, "Add...", "Add files to the selected shared set", this::addFiles);
        button(buttons, "Remove",
                "Remove files from shared sets, or detach selected sets from this chat", this::removeSelection);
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
        Set<Path> paths = new LinkedHashSet<>();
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

    /** Local paths in all sets chosen for this chat, independent of the selected tree rows. */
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

    private void addFiles() {
        Set<String> selected = new LinkedHashSet<>();
        for (Row row : selectedRows()) selected.add(row.setId());
        if (selected.isEmpty() && tree.getItemCount() == 1) {
            selected.add(((Row) tree.getItem(0).getData()).setId());
        }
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
        for (Row row : rows) {
            if (row.path() == null) detached.add(row.setId());
        }
        List<FileSet> library = store.load();
        boolean changed = false;
        for (Row row : rows) {
            if (row.path() == null || detached.contains(row.setId())) continue;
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
        Set<String> lines = new LinkedHashSet<>();
        for (Row row : selectedRows()) {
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
        Text input = inputTarget.get();
        if (lines.isEmpty() || input == null || input.isDisposed()) return;
        int start = input.getSelection().x;
        boolean atLineStart = start == 0 || input.getText().charAt(start - 1) == '\n';
        input.insert((atLineStart ? "" : "\n") + String.join("\n", lines) + "\n");
        input.setFocus();
    }
}
