package com.sodol.dscw.subapps.gitgui;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.git_warp_drive.GitResult;
import com.sodol.git_warp_drive.Warp;
import com.sodol.git_warp_drive.command.*;
import com.sodol.git_warp_drive.exception.GitException;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * QuickGit frame - shows commit history and diffs for a single file.
 *
 * Layout:
 * ┌─────────────────────────────────────────────────┐
 * │ [filepath label]                          [↻]   │
 * ├───────────────┬─────────────────────────────────┤
 * │ Commit List   │  Diff View (Browser)            │
 * │ ───────────── │                                 │
 * │ abc1234       │  - old line                     │
 * │ 2026-01-05    │  + new line                     │
 * │ Fix bug       │                                 │
 * └───────────────┴─────────────────────────────────┘
 */
public class QuickGitFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int MAX_COMMITS = 50;

    private QuickGitFrameSettings settings;
    private final GitGuiSubapp subapp;

    // UI components
    private Label filePathLabel;
    private Button refreshButton;
    private Table commitTable;
    private Browser diffBrowser;
    private SashForm sashForm;

    // State
    private Path currentFile;
    private Path repoRoot;
    private List<CommitEntry> commits = new ArrayList<>();

    // Record for parsed commit entries
    private record CommitEntry(String hash, String date, String subject) {}

    public QuickGitFrame(GitGuiSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        this.pinned = false;  // Not pinned by default
    }

    @Override
    public FrameId getId() {
        return FrameId.of(GitGuiSubapp.class, QuickGitFrame.class, "quickgit");
    }

    @Override
    public String getTitle() {
        if (currentFile != null) {
            return "QuickGit: " + currentFile.getFileName();
        }
        return "QuickGit";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void handleCloseRequest() {
        subapp.onFrameClosed(this);
        this.getApp().getFrameManager().hide(getId());
    }

    @Override
    public void saveInnerUISettings() {
        if (sashForm != null && !sashForm.isDisposed()) {
            int[] weights = sashForm.getWeights();
            if (weights.length == 2) {
                settings.setCommitListWeight(weights[0]);
                settings.setDiffViewWeight(weights[1]);
            }
        }
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = new QuickGitFrameSettings();
        settings.setInstanceId("quickgit");
        AppSettings2.load(settings);

        setLayout(new GridLayout(1, false));

        createToolbar();
        createMainContent();

        addDisposeListener(e -> {
            // Cleanup if needed
        });
    }

    private void createToolbar() {
        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        toolbar.setLayout(new GridLayout(2, false));

        filePathLabel = new Label(toolbar, SWT.NONE);
        filePathLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        filePathLabel.setText("No file selected");

        refreshButton = new Button(toolbar, SWT.PUSH | SWT.FLAT);
        refreshButton.setText("↻");
        refreshButton.setToolTipText("Refresh");
        refreshButton.addListener(SWT.Selection, e -> loadHistory());
    }

    private void createMainContent() {
        sashForm = new SashForm(this, SWT.HORIZONTAL);
        sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Left: Commit list table
        commitTable = new Table(sashForm, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        commitTable.setHeaderVisible(true);
        commitTable.setLinesVisible(true);

        TableColumn hashCol = new TableColumn(commitTable, SWT.NONE);
        hashCol.setText("Hash");
        hashCol.setWidth(70);

        TableColumn dateCol = new TableColumn(commitTable, SWT.NONE);
        dateCol.setText("Date");
        dateCol.setWidth(90);

        TableColumn subjectCol = new TableColumn(commitTable, SWT.NONE);
        subjectCol.setText("Subject");
        subjectCol.setWidth(250);

        commitTable.addListener(SWT.Selection, e -> {
            int idx = commitTable.getSelectionIndex();
            if (idx >= 0 && idx < commits.size()) {
                showDiff(commits.get(idx));
            }
        });

        // Right: Diff browser
        diffBrowser = new Browser(sashForm, SWT.EDGE);
        diffBrowser.setText(getEmptyDiffHtml());

        // Restore sash weights from settings
        sashForm.setWeights(settings.getCommitListWeight(), settings.getDiffViewWeight());
    }

    /**
     * Set the file to display history for.
     * Called by GitGuiSubapp when user opens QuickGit from context menu.
     */
    public void setFile(Path file) {
        this.currentFile = file;
        this.repoRoot = findGitRoot(file);

        if (repoRoot == null) {
            filePathLabel.setText("Not in a git repository: " + file.getFileName());
            commitTable.removeAll();
            commits.clear();
            diffBrowser.setText(getErrorHtml("File is not in a git repository"));
            return;
        }

        filePathLabel.setText(file.toString());
        updateTabText();
        loadHistory();
    }

    /**
     * Find the git repository root for a file.
     */
    private Path findGitRoot(Path file) {
        Path dir = file.getParent();
        while (dir != null) {
            if (dir.resolve(".git").toFile().exists()) {
                return dir;
            }
            dir = dir.getParent();
        }
        return null;
    }

    /**
     * Load commit history for the current file.
     */
    private void loadHistory() {
        if (currentFile == null || repoRoot == null) return;

        commits.clear();
        commitTable.removeAll();

        try {
            Warp warp = subapp.getWarp();

            // Get relative path from repo root
            Path relativePath = repoRoot.relativize(currentFile);

            LogCommand cmd = new LogCommand();
            cmd.workingDirectory(repoRoot);
            cmd.maxCount(MAX_COMMITS);
            cmd.follow();
            cmd.format("%h|%ad|%s");  // hash|date|subject
            cmd.dateFormat("short");
            cmd.path(relativePath);

            GitResult result = warp.execute(cmd);

            if (result.isSuccess()) {
                parseCommits(result.stdout());
                populateTable();

                // Auto-select first commit
                if (!commits.isEmpty()) {
                    commitTable.select(0);
                    showDiff(commits.get(0));
                } else {
                    diffBrowser.setText(getEmptyDiffHtml());
                }
            } else {
                log.warn("Git log failed: {}", result.stderr());
                diffBrowser.setText(getErrorHtml("Failed to load history: " + result.stderr()));
            }

        } catch (GitException e) {
            log.error("Git error loading history", e);
            diffBrowser.setText(getErrorHtml("Git error: " + e.getMessage()));
        }
    }

    private void parseCommits(String output) {
        if (output == null || output.isBlank()) return;

        for (String line : output.split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;

            String[] parts = line.split("\\|", 3);
            if (parts.length >= 3) {
                commits.add(new CommitEntry(parts[0], parts[1], parts[2]));
            } else if (parts.length == 2) {
                commits.add(new CommitEntry(parts[0], parts[1], ""));
            }
        }
    }

    private void populateTable() {
        for (CommitEntry entry : commits) {
            TableItem item = new TableItem(commitTable, SWT.NONE);
            item.setText(0, entry.hash());
            item.setText(1, entry.date());
            item.setText(2, entry.subject());
        }
    }

    /**
     * Show diff for a specific commit.
     */
    private void showDiff(CommitEntry commit) {
        if (currentFile == null || repoRoot == null) return;

        try {
            Warp warp = subapp.getWarp();
            Path relativePath = repoRoot.relativize(currentFile);

            // Try to get diff with parent
            DiffCommand cmd = new DiffCommand();
            cmd.workingDirectory(repoRoot);
            cmd.between(commit.hash() + "^", commit.hash());
            cmd.path(relativePath);

            GitResult result = warp.execute(cmd);

            if (result.isSuccess() && !result.stdout().isBlank()) {
                diffBrowser.setText(renderDiffHtml(commit, result.stdout()));
            } else {
                // Might be first commit (no parent) or no changes to this file
                // Try showing the file at that commit
                diffBrowser.setText(getEmptyDiffHtml("No diff available for this commit"));
            }

        } catch (GitException e) {
            log.error("Git error loading diff", e);
            diffBrowser.setText(getErrorHtml("Git error: " + e.getMessage()));
        }
    }

    // =========================================================================
    // HTML Rendering
    // =========================================================================

    private String getCSS() {
        return """
            body {
                font-family: 'Consolas', 'Courier New', monospace;
                font-size: 10pt;
                margin: 8px;
                background: #ffffff;
            }
            .header {
                background: #f5f5f5;
                padding: 8px;
                margin-bottom: 12px;
                border-radius: 4px;
                border: 1px solid #ddd;
            }
            .header-hash { font-weight: bold; color: #0366d6; }
            .header-date { color: #666; margin-left: 12px; }
            .header-subject { margin-top: 4px; }
            pre {
                margin: 0;
                white-space: pre-wrap;
                word-wrap: break-word;
            }
            .diff-add {
                background: #e6ffec;
                color: #22863a;
            }
            .diff-del {
                background: #ffebe9;
                color: #cb2431;
            }
            .diff-hunk {
                background: #f1f8ff;
                color: #0366d6;
                margin-top: 12px;
                padding: 4px 0;
            }
            .diff-meta {
                color: #666;
            }
            .placeholder {
                color: #888;
                font-style: italic;
                padding: 20px;
                text-align: center;
            }
            .error {
                color: #cb2431;
                background: #ffebe9;
                padding: 12px;
                border-radius: 4px;
            }
            """;
    }

    private String renderDiffHtml(CommitEntry commit, String diff) {
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><style>\n");
        html.append(getCSS());
        html.append("</style></head><body>\n");

        // Header with commit info
        html.append("<div class='header'>\n");
        html.append("  <span class='header-hash'>").append(escapeHtml(commit.hash())).append("</span>");
        html.append("  <span class='header-date'>").append(escapeHtml(commit.date())).append("</span>\n");
        html.append("  <div class='header-subject'>").append(escapeHtml(commit.subject())).append("</div>\n");
        html.append("</div>\n");

        // Diff content
        html.append("<pre>");
        for (String line : diff.split("\n")) {
            String cssClass = getDiffLineClass(line);
            if (cssClass != null) {
                html.append("<span class='").append(cssClass).append("'>");
                html.append(escapeHtml(line));
                html.append("</span>\n");
            } else {
                html.append(escapeHtml(line)).append("\n");
            }
        }
        html.append("</pre>");

        html.append("</body></html>");
        return html.toString();
    }

    private String getDiffLineClass(String line) {
        if (line.startsWith("@@")) return "diff-hunk";
        if (line.startsWith("+") && !line.startsWith("+++")) return "diff-add";
        if (line.startsWith("-") && !line.startsWith("---")) return "diff-del";
        if (line.startsWith("diff ") || line.startsWith("index ") ||
            line.startsWith("---") || line.startsWith("+++")) return "diff-meta";
        return null;
    }

    private String getEmptyDiffHtml() {
        return getEmptyDiffHtml("Select a commit to view diff");
    }

    private String getEmptyDiffHtml(String message) {
        return "<!DOCTYPE html><html><head><style>" + getCSS() +
               "</style></head><body><div class='placeholder'>" +
               escapeHtml(message) + "</div></body></html>";
    }

    private String getErrorHtml(String message) {
        return "<!DOCTYPE html><html><head><style>" + getCSS() +
               "</style></head><body><div class='error'>" +
               escapeHtml(message) + "</div></body></html>";
    }

    private String escapeHtml(String text) {
        if (text == null) return "";
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }
}
