package com.sodol.dscw.subapps.gitwatch;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.MessageBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * GitWatch control panel frame.
 *
 * Layout:
 * ┌─────────────────────────────────────────────────┐
 * │ ● [Pause All / Resume All] [Add Repo]           │
 * ├─────────────────────────────────────────────────┤
 * │ Repos:                                          │
 * │   ● dscw        [Pause]                         │
 * │   ○ archive     [Resume]  (paused)              │
 * ├─────────────────────────────────────────────────┤
 * │ Operation Log (Browser-based with tree view)   │
 * └─────────────────────────────────────────────────┘
 */
public class GitWatchFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private GitWatchFrameSettings settings;
    private final GitWatchSubapp subapp;

    // UI components
    private Button pauseAllButton;
    private Label pollIndicator;
    private Composite repoListComposite;
    private Browser logBrowser;

    // Colors
    private Color colorActive;
    private Color colorPaused;
    private Color colorPolling;

    public GitWatchFrame(GitWatchSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        this.pinned = true;
    }

    @Override
    public FrameId getId() {
        return FrameId.of(GitWatchSubapp.class, GitWatchFrame.class, "main");
    }

    @Override
    public String getTitle() {
        return "Git Watch";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.LEFT_UPPER;
    }

    @Override
    public void handleCloseRequest() {
        subapp.onFrameClosed(this);
        this.getApp().getFrameManager().hide(getId());
    }

    @Override
    public void saveInnerUISettings() {
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = new GitWatchFrameSettings();
        settings.setInstanceId("main");
        AppSettings2.load(settings);

        setLayout(new GridLayout(1, false));
        initColors();
        createToolbar();
        createRepoList();
        createLogBrowser();

        // Initial refresh
        refreshRepoList();
        refreshLogBrowser();

        addDisposeListener(e -> disposeColors());
    }

    private void initColors() {
        Display display = getDisplay();
        colorActive = new Color(display, 0, 180, 0);     // Green
        colorPaused = new Color(display, 128, 128, 128); // Gray
        colorPolling = new Color(display, 220, 180, 0);  // Yellow
    }

    private void disposeColors() {
        if (colorActive != null && !colorActive.isDisposed()) colorActive.dispose();
        if (colorPaused != null && !colorPaused.isDisposed()) colorPaused.dispose();
        if (colorPolling != null && !colorPolling.isDisposed()) colorPolling.dispose();
    }

    // =========================================================================
    // Poll Indicator
    // =========================================================================

    public void onPollStart() {
        Display.getDefault().asyncExec(() -> {
            if (pollIndicator != null && !pollIndicator.isDisposed()) {
                pollIndicator.setForeground(colorPolling);
            }
        });
    }

    public void onPollEnd() {
        Display.getDefault().asyncExec(() -> {
            if (pollIndicator != null && !pollIndicator.isDisposed()) {
                pollIndicator.setForeground(subapp.isGlobalPaused() ? colorPaused : colorActive);
            }
        });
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
        layout.spacing = 6;
        layout.center = true;
        toolbar.setLayout(layout);

        // Poll indicator
        pollIndicator = new Label(toolbar, SWT.NONE);
        pollIndicator.setText("●");
        pollIndicator.setForeground(subapp.isGlobalPaused() ? colorPaused : colorActive);
        pollIndicator.setToolTipText("Poll indicator");

        // Pause All / Resume All button
        pauseAllButton = new Button(toolbar, SWT.PUSH | SWT.FLAT);
        updatePauseAllButton();
        pauseAllButton.addListener(SWT.Selection, e -> toggleGlobalPause());

        // Separator
        new Label(toolbar, SWT.SEPARATOR | SWT.VERTICAL);

        // Add Repo button
        Button addRepoButton = new Button(toolbar, SWT.PUSH | SWT.FLAT);
        addRepoButton.setText("Add Repo...");
        addRepoButton.setToolTipText("Add a repository to watch");
        addRepoButton.addListener(SWT.Selection, e -> addRepo());

        // Refresh button
        Button refreshButton = new Button(toolbar, SWT.PUSH | SWT.FLAT);
        refreshButton.setText("\u21BB");  // ↻
        refreshButton.setToolTipText("Refresh");
        refreshButton.addListener(SWT.Selection, e -> {
            refreshRepoList();
            refreshLogBrowser();
        });
    }

    private void updatePauseAllButton() {
        if (subapp.isGlobalPaused()) {
            pauseAllButton.setText("Resume All");
            pauseAllButton.setToolTipText("Resume watching all repositories");
        } else {
            pauseAllButton.setText("Pause All");
            pauseAllButton.setToolTipText("Pause watching all repositories");
        }
        pauseAllButton.getParent().layout(true);

        // Update indicator
        if (pollIndicator != null && !pollIndicator.isDisposed()) {
            pollIndicator.setForeground(subapp.isGlobalPaused() ? colorPaused : colorActive);
        }
    }

    private void toggleGlobalPause() {
        subapp.setGlobalPaused(!subapp.isGlobalPaused());
        updatePauseAllButton();
        refreshRepoList();
    }

    // =========================================================================
    // Repo List
    // =========================================================================

    private void createRepoList() {
        Group repoGroup = new Group(this, SWT.NONE);
        repoGroup.setText("Repositories");
        repoGroup.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
        repoGroup.setLayout(new FillLayout());

        // Scrollable container
        ScrolledComposite scrolled = new ScrolledComposite(repoGroup, SWT.V_SCROLL);
        scrolled.setExpandHorizontal(true);
        scrolled.setExpandVertical(true);

        repoListComposite = new Composite(scrolled, SWT.NONE);
        repoListComposite.setLayout(new GridLayout(3, false));
        scrolled.setContent(repoListComposite);
    }

    public void refreshRepoList() {
        // Clear existing
        for (Control child : repoListComposite.getChildren()) {
            child.dispose();
        }

        List<WatchedRepo> repos = subapp.getRepos();

        if (repos.isEmpty()) {
            Label emptyLabel = new Label(repoListComposite, SWT.NONE);
            emptyLabel.setText("No repositories configured. Click 'Add Repo...' to add one.");
            emptyLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 3, 1));
        } else {
            for (WatchedRepo repo : repos) {
                createRepoRow(repo);
            }
        }

        repoListComposite.layout(true);
        ((ScrolledComposite) repoListComposite.getParent()).setMinSize(
            repoListComposite.computeSize(SWT.DEFAULT, SWT.DEFAULT));
    }

    private void createRepoRow(WatchedRepo repo) {
        // Status indicator
        Label indicator = new Label(repoListComposite, SWT.NONE);
        indicator.setText(repo.paused() ? "○" : "●");
        indicator.setForeground(repo.paused() ? colorPaused : colorActive);
        indicator.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        // Repo name
        Label nameLabel = new Label(repoListComposite, SWT.NONE);
        String displayText = repo.name();
        if (repo.paused()) {
            displayText += " (paused)";
        }
        nameLabel.setText(displayText);
        nameLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        nameLabel.setToolTipText(repo.path().toString() +
            "\nPoll: " + (repo.pollIntervalMs() / 1000) + "s" +
            ", Debounce: " + (repo.debounceMs() / 1000) + "s");

        // Pause/Resume button
        Button toggleButton = new Button(repoListComposite, SWT.PUSH | SWT.FLAT);
        toggleButton.setText(repo.paused() ? "Resume" : "Pause");
        toggleButton.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        toggleButton.addListener(SWT.Selection, e -> {
            WatchedRepo updated = repo.withPaused(!repo.paused());
            subapp.updateRepo(updated);
            refreshRepoList();
        });

        // Context menu for repo row
        Menu contextMenu = new Menu(nameLabel);
        nameLabel.setMenu(contextMenu);

        MenuItem editItem = new MenuItem(contextMenu, SWT.PUSH);
        editItem.setText("Edit Settings...");
        editItem.addListener(SWT.Selection, e -> editRepo(repo));

        MenuItem removeItem = new MenuItem(contextMenu, SWT.PUSH);
        removeItem.setText("Remove");
        removeItem.addListener(SWT.Selection, e -> {
            MessageBox confirm = new MessageBox(getShell(), SWT.ICON_QUESTION | SWT.YES | SWT.NO);
            confirm.setText("Remove Repository");
            confirm.setMessage("Stop watching " + repo.name() + "?");
            if (confirm.open() == SWT.YES) {
                subapp.removeRepo(repo.path());
                refreshRepoList();
            }
        });
    }

    private void addRepo() {
        GitWatchRepoDialog dialog = new GitWatchRepoDialog(getShell(), null, this.getApp());
        WatchedRepo newRepo = dialog.open();
        if (newRepo != null) {
            subapp.addRepo(newRepo);
            refreshRepoList();
        }
    }

    private void editRepo(WatchedRepo repo) {
        GitWatchRepoDialog dialog = new GitWatchRepoDialog(getShell(), repo, this.getApp());
        WatchedRepo updated = dialog.open();
        if (updated != null) {
            subapp.updateRepo(updated);
            refreshRepoList();
        }
    }

    // =========================================================================
    // Log Browser
    // =========================================================================

    private void createLogBrowser() {
        Group logGroup = new Group(this, SWT.NONE);
        logGroup.setText("Operation Log");
        logGroup.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        logGroup.setLayout(new FillLayout());

        logBrowser = new Browser(logGroup, SWT.EDGE);
    }

    public void refreshLogBrowser() {
        List<OpRecord> ops = subapp.getService().getOperationLog();
        String html = buildLogHtml(ops);
        logBrowser.setText(html);
    }

    public void onNewOperation(OpRecord op) {
        // Refresh the log when a new operation arrives
        refreshLogBrowser();
    }

    private String buildLogHtml(List<OpRecord> ops) {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html><head><style>");
        sb.append(getLogCss());
        sb.append("</style></head><body>");

        if (ops.isEmpty()) {
            sb.append("<p class='empty'>No operations yet.</p>");
        } else {
            // Show newest first
            for (int i = ops.size() - 1; i >= 0; i--) {
                OpRecord op = ops.get(i);
                sb.append(renderOpRecord(op));
            }
        }

        sb.append("</body></html>");
        return sb.toString();
    }

    private String getLogCss() {
        return """
            body {
                font-family: Segoe UI, sans-serif;
                font-size: 12px;
                margin: 4px;
                background: #ffffff;
            }
            .empty {
                color: #888;
                font-style: italic;
            }
            .op {
                margin-bottom: 6px;
                border: 1px solid #ddd;
                border-radius: 3px;
                background: #fafafa;
            }
            .op-header {
                padding: 6px 8px;
                cursor: pointer;
                display: flex;
                align-items: center;
            }
            .op-header:hover {
                background: #f0f0f0;
            }
            .op-time {
                color: #666;
                margin-right: 8px;
                font-family: Consolas, monospace;
            }
            .op-repo {
                font-weight: bold;
                margin-right: 8px;
            }
            .op-summary {
                color: #333;
            }
            .op-commit .op-summary {
                color: #006400;
            }
            .op-error .op-summary {
                color: #b00000;
            }
            details summary {
                list-style: none;
            }
            details summary::-webkit-details-marker {
                display: none;
            }
            .op-details {
                padding: 8px 12px;
                border-top: 1px solid #eee;
                background: #f8f8f8;
            }
            .section-title {
                font-weight: bold;
                color: #555;
                margin: 8px 0 4px 0;
                font-size: 11px;
            }
            .section-title:first-child {
                margin-top: 0;
            }
            .cmd {
                font-family: Consolas, monospace;
                font-size: 11px;
                color: #0066cc;
                margin: 2px 0;
                padding: 2px 4px;
                background: #e8f0ff;
                border-radius: 2px;
            }
            .tree {
                font-family: Consolas, monospace;
                font-size: 11px;
                color: #333;
            }
            .tree-folder {
                color: #666;
                font-weight: bold;
            }
            .tree-file {
                color: #006400;
            }
            .tree-indent {
                color: #ccc;
            }
            """;
    }

    private String renderOpRecord(OpRecord op) {
        String typeClass = op.type() == OpRecord.OpType.COMMIT ? "op-commit" : "op-error";
        String icon = op.type() == OpRecord.OpType.COMMIT ? "✓" : "✗";

        StringBuilder sb = new StringBuilder();
        sb.append("<div class='op ").append(typeClass).append("'>");
        sb.append("<details>");
        sb.append("<summary class='op-header'>");
        sb.append("<span class='op-time'>").append(escapeHtml(op.getTimeString())).append("</span>");
        sb.append("<span class='op-repo'>").append(escapeHtml(op.repoName())).append("</span>");
        sb.append("<span class='op-summary'>").append(icon).append(" ").append(escapeHtml(op.summary())).append("</span>");
        sb.append("</summary>");

        sb.append("<div class='op-details'>");

        // Commands section
        if (!op.commandsExecuted().isEmpty()) {
            sb.append("<div class='section-title'>Commands:</div>");
            for (String cmd : op.commandsExecuted()) {
                sb.append("<div class='cmd'>").append(escapeHtml(cmd)).append("</div>");
            }
        }

        // Files section with tree view
        if (!op.filePaths().isEmpty()) {
            sb.append("<div class='section-title'>Files:</div>");
            sb.append("<div class='tree'>");
            sb.append(buildFileTree(op.filePaths()));
            sb.append("</div>");
        }

        sb.append("</div>");
        sb.append("</details>");
        sb.append("</div>");
        return sb.toString();
    }

    /**
     * Build a tree view of file paths.
     */
    private String buildFileTree(List<String> paths) {
        // Build tree structure
        TreeNode root = new TreeNode("");
        for (String path : paths) {
            String normalized = path.replace('/', '\\');
            String[] parts = normalized.split("\\\\");
            TreeNode current = root;
            for (int i = 0; i < parts.length; i++) {
                boolean isFile = (i == parts.length - 1);
                current = current.getOrCreateChild(parts[i], isFile);
            }
        }

        // Collapse single-child chains
        root.collapse();

        // Render
        StringBuilder sb = new StringBuilder();
        renderTreeNode(sb, root, "", true);
        return sb.toString();
    }

    private void renderTreeNode(StringBuilder sb, TreeNode node, String prefix, boolean isRoot) {
        if (!isRoot) {
            sb.append("<div>");
            sb.append("<span class='tree-indent'>").append(escapeHtml(prefix)).append("</span>");
            if (node.isFile) {
                sb.append("<span class='tree-file'>").append(escapeHtml(node.name)).append("</span>");
            } else {
                sb.append("<span class='tree-folder'>").append(escapeHtml(node.name)).append("/</span>");
            }
            sb.append("</div>");
        }

        // Sort children: folders first, then files
        List<TreeNode> folders = new ArrayList<>();
        List<TreeNode> files = new ArrayList<>();
        for (TreeNode child : node.children.values()) {
            if (child.isFile) {
                files.add(child);
            } else {
                folders.add(child);
            }
        }
        folders.sort(Comparator.comparing(n -> n.name));
        files.sort(Comparator.comparing(n -> n.name));

        List<TreeNode> sorted = new ArrayList<>();
        sorted.addAll(folders);
        sorted.addAll(files);

        for (int i = 0; i < sorted.size(); i++) {
            TreeNode child = sorted.get(i);
            boolean isLast = (i == sorted.size() - 1);
            String childPrefix = isRoot ? "" : prefix + (isLast ? "    " : "│   ");
            String connector = isRoot ? "" : (isLast ? "└── " : "├── ");

            if (!isRoot) {
                renderTreeNode(sb, child, prefix + (isLast ? "    " : "│   "), false);
            } else {
                // Root level - no prefix
                renderTreeNode(sb, child, "", false);
            }
        }
    }

    private String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    // =========================================================================
    // Tree Node Helper
    // =========================================================================

    private static class TreeNode {
        String name;
        boolean isFile;
        Map<String, TreeNode> children = new LinkedHashMap<>();

        TreeNode(String name) {
            this.name = name;
        }

        TreeNode getOrCreateChild(String name, boolean isFile) {
            TreeNode child = children.get(name);
            if (child == null) {
                child = new TreeNode(name);
                child.isFile = isFile;
                children.put(name, child);
            }
            return child;
        }

        /**
         * Collapse single-child folder chains.
         * e.g., src -> main -> java becomes src/main/java
         */
        void collapse() {
            // First collapse children
            for (TreeNode child : children.values()) {
                child.collapse();
            }

            // Then collapse this node if it has a single non-file child
            while (children.size() == 1) {
                TreeNode onlyChild = children.values().iterator().next();
                if (onlyChild.isFile) break;

                // Merge names
                this.name = this.name.isEmpty() ? onlyChild.name : this.name + "\\" + onlyChild.name;
                this.children = onlyChild.children;
            }
        }
    }

    // =========================================================================
    // Font Support
    // =========================================================================

    @Override
    public void onGlobalFontChanged(Font font) {
        // Refresh UI with new font
        refreshRepoList();
    }
}
