package com.sodol.japp.subapps.git_ui;

import com.sodol.git_warp_drive.GitResult;
import com.sodol.git_warp_drive.Warp;
import com.sodol.git_warp_drive.command.RevParseCommand;
import com.sodol.git_warp_drive.command.StatusCommand;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.DSThread;
import com.sodol.japp.core.FrameStateTransition;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SectionedBar3;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.List;

/**
 * Git view frame.
 *
 * <p>A self-contained git workspace view. The user selects any repository via the
 * toolbar "Select repo..." button; the toolbar shows the current repository path.
 * The frame is multi-instance and not bound to a repository — the selection can
 * change at any time.
 *
 * <p>Shows {@code git status} as a structured view: a branch header
 * (branch, upstream, ahead/behind) and a tree grouped into Staged / Changed /
 * Untracked. Status is read with {@code --porcelain --branch --untracked-files=all}
 * and parsed by {@link GitStatus}.
 *
 * <p>Implements {@link DS_SingleRowCfg}: the selected {@code repoPath} is the only
 * persisted field. Pinning and persistence are inherited from {@link ContentFrame}.
 */
public class GitUiFrame extends ContentFrame implements DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String NO_REPO_TITLE = "(no repo)";

    /** The currently selected repository directory. Null means none selected yet. */
    @DS_ORM
    private Path repoPath;

    private Text repoPathField;
    private Label branchLabel;
    private Tree statusTree;

    public GitUiFrame(GitUiSubapp subapp) {
        super(subapp);
    }

    @Override
    public GitUiSubapp getOwnerSubapp() {
        return (GitUiSubapp) super.getOwnerSubapp();
    }

    // =========================================================================
    // ContentFrame
    // =========================================================================

    @Override
    public String getTitle() {
        if (repoPath == null) {
            return NO_REPO_TITLE;
        }
        Path name = repoPath.getFileName();
        return name != null ? name.toString() : repoPath.toString();
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        GridLayout mainLayout = new GridLayout(1, false);
        mainLayout.marginWidth = 0;
        mainLayout.marginHeight = 0;
        mainLayout.verticalSpacing = 0;
        setLayout(mainLayout);

        // Toolbar: "Select repo..." button + current repository path + Refresh.
        SectionedBar3 toolbar = new SectionedBar3(this, getApp().getAppFontDataCfg().toFontData());
        toolbar.getSectionLeft().addButton("Select repo...", "Choose a git repository directory", this::selectRepo);

        repoPathField = new Text(toolbar.getSectionCenter().getComposite(), SWT.SINGLE | SWT.READ_ONLY | SWT.BORDER);
        repoPathField.setLayoutData(new RowData(360, SWT.DEFAULT));

        toolbar.getSectionRight().addButton("Refresh", "Refresh git status", this::refreshStatus);
        toolbar.requestLayout();

        // Content area: branch header + status tree.
        Composite content = new Composite(this, SWT.NONE);
        content.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        GridLayout contentLayout = new GridLayout(1, false);
        content.setLayout(contentLayout);

        branchLabel = new Label(content, SWT.NONE);
        branchLabel.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        statusTree = new Tree(content, SWT.BORDER | SWT.SINGLE);
        statusTree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Render whatever repoPath currently holds. For a restored pinned frame,
        // loadPersistenceSuffix runs after createContent and triggers a refresh.
        updateRepoDisplay();
        refreshStatus();

        layout(true);
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        if (t.becameVisible()) {
            refreshStatus();
        }
    }

    // =========================================================================
    // Repository selection
    // =========================================================================

    private void selectRepo() {
        DirectoryDialog dialog = new DirectoryDialog(getShell());
        dialog.setText("Select Git Repository");
        if (repoPath != null) {
            dialog.setFilterPath(repoPath.toString());
        }

        String chosen = dialog.open();
        if (chosen == null) {
            return;
        }

        repoPath = Path.of(chosen);
        log.info("Git view repository set to: {}", repoPath);
        updateRepoDisplay();
        refreshStatus();
    }

    private void updateRepoDisplay() {
        if (repoPathField != null && !repoPathField.isDisposed()) {
            repoPathField.setText(repoPath != null ? repoPath.toString() : "");
        }
        updateTabText();
    }

    // =========================================================================
    // Status
    // =========================================================================

    /**
     * Run rev-parse (validate work tree) then status on a worker thread; apply the
     * parsed result on the UI thread. No-op if no repository is selected.
     */
    private void refreshStatus() {
        if (repoPath == null) {
            setBranchText("No repository selected.");
            clearTree();
            return;
        }

        Path repo = repoPath;
        setBranchText("Loading...");

        DSThread worker = new DSThread(this, () -> runStatus(repo), "git status");
        worker.start();
    }

    /** Runs on the worker thread. */
    private void runStatus(Path repo) {
        Warp warp = getOwnerSubapp().getWarp();
        try {
            GitResult check = warp.execute(new RevParseCommand()
                    .checkInsideWorkTree()
                    .workingDirectoryRaw(repo.toString()));
            if (!check.isSuccess() || !check.stdout().trim().equals("true")) {
                postNotARepo();
                return;
            }

            GitResult status = warp.execute(new StatusCommand()
                    .porcelain()
                    .branch()
                    .untrackedFiles()
                    .workingDirectoryRaw(repo.toString()));
            if (!status.isSuccess()) {
                postError(status.stderr().isBlank() ? status.stdout() : status.stderr());
                return;
            }

            GitStatus parsed = GitStatus.parse(status.stdoutLines());
            postStatus(parsed);

        } catch (Exception e) {
            log.error("git status failed for {}", repo, e);
            postError(e.getMessage());
        }
    }

    private void postNotARepo() {
        runOnUi(() -> {
            setBranchText("Not a git repository.");
            clearTree();
        });
    }

    private void postError(String message) {
        runOnUi(() -> {
            setBranchText("Error: " + message);
            clearTree();
        });
    }

    private void postStatus(GitStatus status) {
        runOnUi(() -> applyStatus(status));
    }

    /** Runs on the UI thread. */
    private void applyStatus(GitStatus status) {
        setBranchText(formatBranch(status));
        clearTree();

        if (status.isClean()) {
            TreeItem clean = new TreeItem(statusTree, SWT.NONE);
            clean.setText("Working tree clean");
            return;
        }

        addGroup("Staged", status.staged());
        addGroup("Changed", status.changed());
        addGroup("Untracked", status.untracked());
    }

    private void addGroup(String name, List<GitStatus.Entry> entries) {
        if (entries.isEmpty()) {
            return;
        }
        TreeItem group = new TreeItem(statusTree, SWT.NONE);
        group.setText(name + " (" + entries.size() + ")");
        for (GitStatus.Entry entry : entries) {
            TreeItem item = new TreeItem(group, SWT.NONE);
            item.setText(entry.code() + "  " + entry.path());
        }
        group.setExpanded(true);
    }

    private String formatBranch(GitStatus status) {
        if (status.isDetached()) {
            return "Detached HEAD";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(status.branch() != null ? status.branch() : "(unknown)");
        if (status.upstream() != null) {
            sb.append(" → ").append(status.upstream());   // →
        } else {
            sb.append(" (no upstream)");
        }
        if (status.ahead() > 0) {
            sb.append("   ↑").append(status.ahead());     // ↑
        }
        if (status.behind() > 0) {
            sb.append("   ↓").append(status.behind());    // ↓
        }
        if (status.isNoCommitsYet()) {
            sb.append("   (no commits yet)");
        }
        return sb.toString();
    }

    private void setBranchText(String text) {
        if (branchLabel != null && !branchLabel.isDisposed()) {
            branchLabel.setText(text);
            branchLabel.requestLayout();
        }
    }

    private void clearTree() {
        if (statusTree != null && !statusTree.isDisposed()) {
            statusTree.removeAll();
        }
    }

    private void runOnUi(Runnable action) {
        if (isDisposed()) {
            return;
        }
        getDisplay().asyncExec(() -> {
            if (!isDisposed()) {
                action.run();
            }
        });
    }

    // =========================================================================
    // Persistence
    // =========================================================================

    @Override
    public void loadPersistenceSuffix(com.fasterxml.jackson.databind.node.ObjectNode suffix) {
        super.loadPersistenceSuffix(suffix);
        // Fields are now populated from the suffix — reflect them and refresh.
        updateRepoDisplay();
        refreshStatus();
    }

    public Path getRepoPath() {
        return repoPath;
    }
}
