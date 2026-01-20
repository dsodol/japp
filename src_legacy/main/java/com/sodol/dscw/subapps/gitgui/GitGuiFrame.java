package com.sodol.dscw.subapps.gitgui;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.git_warp_drive.GitResult;
import com.sodol.git_warp_drive.Warp;
import com.sodol.git_warp_drive.command.*;
import com.sodol.git_warp_drive.exception.GitException;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.MessageBox;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.*;

/**
 * Git GUI frame - displays git status for selected project.
 *
 * Layout:
 * ┌─────────────────────────────────────────────────┐
 * │ [Project ▼] [⚙] │ [Commit...] [↻] [⊞/≡]        │
 * ├─────────────────────────────────────────────────┤
 * │ Branch: main                                    │
 * ├─────────────────────────────────────────────────┤
 * │ ▼ Changes (1 file)                              │
 * │   ▼ src\main\java\com\sodol\infra (1 file)     │
 * │       SandboxRegistryVirtual.java              │
 * │ ▼ Unversioned Files (43 files)                 │
 * │   ▼ src\main\java\com\sodol\git_warp_drive     │
 * │     ▼ add (1 file)                             │
 * │         AddOptions.java                        │
 * └─────────────────────────────────────────────────┘
 */
public class GitGuiFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int REFRESH_INTERVAL_MS = 3000;  // 3 seconds

    private GitGuiFrameSettings settings;
    private final GitGuiSubapp subapp;

    // Toolbar components
    private Combo projectCombo;
    private Button settingsButton;
    private Button commitButton;
    private Button refreshButton;
    private Button viewToggleButton;

    // Status bar
    private Label branchLabel;

    // Main content
    private Tree fileTree;

    // State
    private Path currentProject;
    private boolean flatView = false;  // Default to tree view

    // Auto-refresh
    private Runnable refreshRunnable;
    private boolean autoRefreshEnabled = true;

    // Colors for file status
    private Color colorModified;
    private Color colorAdded;
    private Color colorUntracked;
    private Color colorDeleted;
    private Color colorFolder;

    public GitGuiFrame(GitGuiSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        this.pinned = true;
    }

    @Override
    public FrameId getId() {
        return FrameId.of(GitGuiSubapp.class, GitGuiFrame.class, "main");
    }

    @Override
    public String getTitle() {
        return "Git";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.LEFT_UPPER;
    }

    @Override
    public void handleCloseRequest() {
        stopAutoRefresh();
        subapp.onFrameClosed(this);
        this.getApp().getFrameManager().hide(getId());
    }

    @Override
    public void saveInnerUISettings() {
        settings.setSelectedProjectIndex(projectCombo.getSelectionIndex());
        settings.setFlatView(flatView);
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = new GitGuiFrameSettings();
        settings.setInstanceId("main");
        AppSettings2.load(settings);

        // Restore view mode from settings
        flatView = settings.isFlatView();

        setLayout(new GridLayout(1, false));
        initColors();
        createToolbar();
        createBranchBar();
        createFileTree();

        // Initial load with persisted project selection
        refreshProjectList();

        // Start auto-refresh
        startAutoRefresh();

        addDisposeListener(e -> {
            stopAutoRefresh();
            disposeColors();
        });
    }

    private void initColors() {
        Display display = getDisplay();
        colorModified = new Color(display, 0, 0, 180);     // Blue
        colorAdded = new Color(display, 0, 128, 0);        // Green
        colorUntracked = new Color(display, 139, 69, 19);  // Brown
        colorDeleted = new Color(display, 128, 128, 128);  // Gray
        colorFolder = new Color(display, 100, 100, 100);   // Dark gray for folders
    }

    private void disposeColors() {
        if (colorModified != null && !colorModified.isDisposed()) colorModified.dispose();
        if (colorAdded != null && !colorAdded.isDisposed()) colorAdded.dispose();
        if (colorUntracked != null && !colorUntracked.isDisposed()) colorUntracked.dispose();
        if (colorDeleted != null && !colorDeleted.isDisposed()) colorDeleted.dispose();
        if (colorFolder != null && !colorFolder.isDisposed()) colorFolder.dispose();
    }

    // =========================================================================
    // Auto-Refresh
    // =========================================================================

    private void startAutoRefresh() {
        if (refreshRunnable != null) return;

        refreshRunnable = new Runnable() {
            @Override
            public void run() {
                if (isDisposed() || !autoRefreshEnabled) return;
                refresh();
                getDisplay().timerExec(REFRESH_INTERVAL_MS, this);
            }
        };
        getDisplay().timerExec(REFRESH_INTERVAL_MS, refreshRunnable);
        log.debug("Auto-refresh started");
    }

    private void stopAutoRefresh() {
        autoRefreshEnabled = false;
        refreshRunnable = null;
        log.debug("Auto-refresh stopped");
    }

    // =========================================================================
    // Toolbar
    // =========================================================================

    private void createToolbar() {
        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        RowLayout layout = new RowLayout(SWT.HORIZONTAL);
        layout.marginTop = 2;
        layout.marginBottom = 2;
        layout.marginLeft = 4;
        layout.spacing = 4;
        toolbar.setLayout(layout);

        // Project dropdown
        projectCombo = new Combo(toolbar, SWT.DROP_DOWN | SWT.READ_ONLY);
        projectCombo.setLayoutData(new RowData(200, SWT.DEFAULT));
        projectCombo.addListener(SWT.Selection, e -> onProjectSelected());

        // Settings button
        settingsButton = new Button(toolbar, SWT.PUSH | SWT.FLAT);
        settingsButton.setText("\u2699");  // ⚙
        settingsButton.setToolTipText("Manage Projects");
        settingsButton.addListener(SWT.Selection, e -> openProjectManager());

        // Separator
        new Label(toolbar, SWT.SEPARATOR | SWT.VERTICAL);

        // Commit button
        commitButton = new Button(toolbar, SWT.PUSH | SWT.FLAT);
        commitButton.setText("Commit...");
        commitButton.setToolTipText("Commit all changes");
        commitButton.addListener(SWT.Selection, e -> doCommit());

        // Refresh button
        refreshButton = new Button(toolbar, SWT.PUSH | SWT.FLAT);
        refreshButton.setText("\u21BB");  // ↻
        refreshButton.setToolTipText("Refresh");
        refreshButton.addListener(SWT.Selection, e -> refresh());

        // View toggle button
        viewToggleButton = new Button(toolbar, SWT.PUSH | SWT.FLAT);
        updateViewToggleButton();
        viewToggleButton.setToolTipText("Toggle flat/tree view");
        viewToggleButton.addListener(SWT.Selection, e -> toggleView());
    }

    private void updateViewToggleButton() {
        viewToggleButton.setText(flatView ? "\u229E" : "\u2261");  // ⊞ (tree) or ≡ (flat)
    }

    // =========================================================================
    // Branch Bar
    // =========================================================================

    private void createBranchBar() {
        Composite bar = new Composite(this, SWT.NONE);
        bar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        bar.setLayout(new GridLayout(1, false));

        branchLabel = new Label(bar, SWT.NONE);
        branchLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        branchLabel.setText("Branch: (no project selected)");
    }

    // =========================================================================
    // File Tree
    // =========================================================================

    private void createFileTree() {
        fileTree = new Tree(this, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL);
        fileTree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        Font font = this.getApp().getAppFont();
        if (font != null) {
            fileTree.setFont(font);
        }

        // Context menu
        Menu contextMenu = new Menu(fileTree);
        fileTree.setMenu(contextMenu);
        contextMenu.addListener(SWT.Show, e -> populateContextMenu(contextMenu));
    }

    private void populateContextMenu(Menu menu) {
        for (MenuItem item : menu.getItems()) {
            item.dispose();
        }

        TreeItem[] selection = fileTree.getSelection();
        if (selection.length == 0) return;

        TreeItem item = selection[0];
        Object data = item.getData();

        if (data instanceof FileEntry entry) {
            if (entry.status == FileStatus.UNTRACKED) {
                MenuItem addItem = new MenuItem(menu, SWT.PUSH);
                addItem.setText("Add to Git");
                addItem.addListener(SWT.Selection, e -> addFile(entry.path));
            } else if (entry.status == FileStatus.MODIFIED) {
                MenuItem revertItem = new MenuItem(menu, SWT.PUSH);
                revertItem.setText("Revert Changes");
                revertItem.addListener(SWT.Selection, e -> revertFile(entry.path));
            }
        } else if (data instanceof String category) {
            if ("untracked".equals(category)) {
                MenuItem addAllItem = new MenuItem(menu, SWT.PUSH);
                addAllItem.setText("Add All to Git");
                addAllItem.addListener(SWT.Selection, e -> addAllUntracked());
            }
        }
    }

    // =========================================================================
    // Project Management
    // =========================================================================

    private void refreshProjectList() {
        projectCombo.removeAll();
        java.util.List<Path> projects = subapp.getProjects();
        for (Path p : projects) {
            projectCombo.add(p.getFileName().toString() + " - " + p);
        }

        if (!projects.isEmpty()) {
            // Restore persisted project selection, or default to first
            int idx = settings.getSelectedProjectIndex();
            if (idx < 0 || idx >= projects.size()) {
                idx = 0;
            }
            projectCombo.select(idx);
            currentProject = projects.get(idx);
            refresh();
        } else {
            currentProject = null;
            branchLabel.setText("Branch: (no project configured)");
            fileTree.removeAll();
        }
    }

    private void onProjectSelected() {
        int idx = projectCombo.getSelectionIndex();
        java.util.List<Path> projects = subapp.getProjects();
        if (idx >= 0 && idx < projects.size()) {
            currentProject = projects.get(idx);
            refresh();
        }
    }

    private void openProjectManager() {
        GitProjectManagerDialog dialog = new GitProjectManagerDialog(getShell(), this.getApp(), subapp);
        dialog.open();
        refreshProjectList();
    }

    // =========================================================================
    // Git Operations
    // =========================================================================

    public void refresh() {
        if (currentProject == null) return;
        if (isDisposed()) return;

        Warp warp = subapp.getWarp();

        // Get branch name
        try {
            RevParseCommand cmd = new RevParseCommand();
            cmd.workingDirectory(currentProject);
            cmd.abbrevRef();
            cmd.ref("HEAD");
            GitResult branchResult = warp.execute(cmd);

            if (branchResult.isSuccess()) {
                String branch = branchResult.stdout().trim();
                branchLabel.setText("Branch: " + branch);
            } else {
                branchLabel.setText("Branch: (error)");
            }
        } catch (GitException e) {
            log.warn("Failed to get branch name: {}", e.getMessage());
            branchLabel.setText("Branch: (error)");
        }

        // Get status with all untracked files
        try {
            StatusCommand statusCmd = new StatusCommand();
            statusCmd.workingDirectory(currentProject);
            statusCmd.porcelain();
            statusCmd.untrackedFiles();  // Show untracked files
            GitResult statusResult = warp.execute(statusCmd);

            if (statusResult.isSuccess()) {
                java.util.List<FileEntry> entries = parseStatus(statusResult.stdoutLines());
                updateTree(entries);
            } else {
                log.warn("Git status failed: {}", statusResult.stderr());
            }
        } catch (GitException e) {
            log.warn("Failed to get git status: {}", e.getMessage());
        }
    }

    private java.util.List<FileEntry> parseStatus(java.util.List<String> lines) {
        java.util.List<FileEntry> entries = new ArrayList<>();
        for (String line : lines) {
            if (line.length() < 4) continue;

            char x = line.charAt(0);
            char y = line.charAt(1);
            String path = line.substring(3);

            FileStatus status = determineStatus(x, y);
            entries.add(new FileEntry(path, status));
        }
        return entries;
    }

    private FileStatus determineStatus(char x, char y) {
        if (x == '?' && y == '?') return FileStatus.UNTRACKED;
        if (x == 'A' || y == 'A') return FileStatus.ADDED;
        if (x == 'D' || y == 'D') return FileStatus.DELETED;
        if (x == 'M' || y == 'M') return FileStatus.MODIFIED;
        if (x == 'R' || y == 'R') return FileStatus.MODIFIED;
        return FileStatus.MODIFIED;
    }

    private void updateTree(java.util.List<FileEntry> entries) {
        fileTree.removeAll();

        // Group by status category
        java.util.List<FileEntry> changes = new ArrayList<>();
        java.util.List<FileEntry> untracked = new ArrayList<>();

        for (FileEntry e : entries) {
            if (e.status == FileStatus.UNTRACKED) {
                untracked.add(e);
            } else {
                changes.add(e);
            }
        }

        // Create category nodes
        if (!changes.isEmpty()) {
            TreeItem changesNode = new TreeItem(fileTree, SWT.NONE);
            changesNode.setText("Changes  " + changes.size() + " files");
            changesNode.setData("changes");
            if (flatView) {
                addFlatFiles(changesNode, changes);
            } else {
                addTreeFiles(changesNode, changes);
            }
            changesNode.setExpanded(true);
        }

        if (!untracked.isEmpty()) {
            TreeItem untrackedNode = new TreeItem(fileTree, SWT.NONE);
            untrackedNode.setText("Unversioned Files  " + untracked.size() + " files");
            untrackedNode.setData("untracked");
            if (flatView) {
                addFlatFiles(untrackedNode, untracked);
            } else {
                addTreeFiles(untrackedNode, untracked);
            }
            untrackedNode.setExpanded(true);
        }
    }

    /**
     * Add files as flat list (just filenames with full path in data).
     */
    private void addFlatFiles(TreeItem parent, java.util.List<FileEntry> entries) {
        for (FileEntry entry : entries) {
            TreeItem item = new TreeItem(parent, SWT.NONE);
            item.setText(entry.path);
            item.setData(entry);
            item.setForeground(getColorForStatus(entry.status));
        }
    }

    /**
     * Add files as directory tree structure.
     */
    private void addTreeFiles(TreeItem parent, java.util.List<FileEntry> entries) {
        // Build directory structure
        Map<String, DirNode> dirMap = new LinkedHashMap<>();
        DirNode root = new DirNode("");

        for (FileEntry entry : entries) {
            String path = entry.path.replace('/', '\\');  // Normalize to backslash
            String[] parts = path.split("\\\\");

            DirNode current = root;
            StringBuilder pathBuilder = new StringBuilder();

            for (int i = 0; i < parts.length - 1; i++) {
                if (pathBuilder.length() > 0) pathBuilder.append("\\");
                pathBuilder.append(parts[i]);
                String dirPath = pathBuilder.toString();

                DirNode child = current.children.get(parts[i]);
                if (child == null) {
                    child = new DirNode(dirPath);
                    current.children.put(parts[i], child);
                }
                current = child;
            }

            // Add file to current directory
            current.files.add(entry);
        }

        // Render tree recursively
        renderDirNode(parent, root, true);
    }

    private void renderDirNode(TreeItem parent, DirNode node, boolean isRoot) {
        // First, collapse single-child directory chains
        // e.g., src -> main -> java -> com -> sodol becomes "src\main\java\com\sodol"
        if (!isRoot && node.files.isEmpty() && node.children.size() == 1) {
            // Get the single child
            Map.Entry<String, DirNode> entry = node.children.entrySet().iterator().next();
            DirNode child = entry.getValue();

            // Merge paths
            child.displayPath = node.displayPath + "\\" + entry.getKey();
            renderDirNode(parent, child, false);
            return;
        }

        TreeItem dirItem = parent;

        if (!isRoot && !node.displayPath.isEmpty()) {
            // Count total files in this subtree
            int fileCount = countFiles(node);

            dirItem = new TreeItem(parent, SWT.NONE);
            String dirName = node.displayPath;
            dirItem.setText(dirName + "  " + fileCount + " file" + (fileCount == 1 ? "" : "s"));
            dirItem.setData("folder:" + node.displayPath);
            dirItem.setForeground(colorFolder);
            dirItem.setExpanded(true);
        }

        // Add subdirectories first
        for (Map.Entry<String, DirNode> entry : node.children.entrySet()) {
            DirNode child = entry.getValue();
            if (child.displayPath == null || child.displayPath.isEmpty()) {
                child.displayPath = entry.getKey();
            }
            renderDirNode(dirItem, child, false);
        }

        // Add files
        for (FileEntry file : node.files) {
            TreeItem fileItem = new TreeItem(dirItem, SWT.NONE);
            String fileName = Path.of(file.path).getFileName().toString();
            fileItem.setText(fileName);
            fileItem.setData(file);
            fileItem.setForeground(getColorForStatus(file.status));
        }

        if (dirItem != parent) {
            dirItem.setExpanded(true);
        }
    }

    private int countFiles(DirNode node) {
        int count = node.files.size();
        for (DirNode child : node.children.values()) {
            count += countFiles(child);
        }
        return count;
    }

    private Color getColorForStatus(FileStatus status) {
        return switch (status) {
            case MODIFIED -> colorModified;
            case ADDED -> colorAdded;
            case UNTRACKED -> colorUntracked;
            case DELETED -> colorDeleted;
        };
    }

    private void toggleView() {
        flatView = !flatView;
        updateViewToggleButton();
        refresh();
    }

    // =========================================================================
    // Git Actions
    // =========================================================================

    private void doCommit() {
        if (currentProject == null) return;

        GitCommitDialog dialog = new GitCommitDialog(getShell(), this.getApp());
        String message = dialog.open();
        if (message == null || message.isBlank()) return;

        try {
            Warp warp = subapp.getWarp();

            AddCommand addCmd = new AddCommand();
            addCmd.workingDirectory(currentProject);
            addCmd.all();
            warp.execute(addCmd);

            CommitCommand commitCmd = new CommitCommand();
            commitCmd.workingDirectory(currentProject);
            commitCmd.message(message);
            GitResult result = warp.execute(commitCmd);

            if (result.isSuccess()) {
                log.info("Committed: {}", message);
                refresh();
            } else {
                MessageBox mb = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
                mb.setText("Commit Failed");
                mb.setMessage(result.stderr());
                mb.open();
            }
        } catch (GitException e) {
            log.error("Commit failed", e);
            MessageBox mb = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
            mb.setText("Commit Failed");
            mb.setMessage(e.getMessage());
            mb.open();
        }
    }

    private void addFile(String filePath) {
        if (currentProject == null) return;

        try {
            Warp warp = subapp.getWarp();
            AddCommand cmd = new AddCommand();
            cmd.workingDirectory(currentProject);
            cmd.path(Path.of(filePath));
            warp.execute(cmd);
            refresh();
        } catch (GitException e) {
            log.error("Failed to add file: {}", filePath, e);
        }
    }

    private void addAllUntracked() {
        if (currentProject == null) return;

        try {
            Warp warp = subapp.getWarp();
            AddCommand cmd = new AddCommand();
            cmd.workingDirectory(currentProject);
            cmd.all();
            warp.execute(cmd);
            refresh();
        } catch (GitException e) {
            log.error("Failed to add all files", e);
        }
    }

    private void revertFile(String filePath) {
        if (currentProject == null) return;

        MessageBox confirm = new MessageBox(getShell(), SWT.ICON_WARNING | SWT.YES | SWT.NO);
        confirm.setText("Revert Changes");
        confirm.setMessage("Revert changes to " + filePath + "?\n\nThis cannot be undone.");
        if (confirm.open() != SWT.YES) return;

        try {
            Warp warp = subapp.getWarp();
            CheckoutCommand cmd = new CheckoutCommand();
            cmd.workingDirectory(currentProject);
            cmd.ref("HEAD");
            cmd.path(Path.of(filePath));
            warp.execute(cmd);
            refresh();
        } catch (GitException e) {
            log.error("Failed to revert file: {}", filePath, e);
        }
    }

    // =========================================================================
    // Font Support
    // =========================================================================

    @Override
    public void onGlobalFontChanged(Font font) {
        if (fileTree != null && !fileTree.isDisposed()) {
            fileTree.setFont(font);
        }
    }

    // =========================================================================
    // Inner Classes
    // =========================================================================

    private enum FileStatus {
        MODIFIED, ADDED, UNTRACKED, DELETED
    }

    private record FileEntry(String path, FileStatus status) {}

    /**
     * Helper class for building directory tree structure.
     */
    private static class DirNode {
        String displayPath;
        final Map<String, DirNode> children = new LinkedHashMap<>();
        final java.util.List<FileEntry> files = new ArrayList<>();

        DirNode(String path) {
            this.displayPath = path;
        }
    }
}
