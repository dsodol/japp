package com.sodol.japp.subapps.git_ui;

import com.sodol.git_warp_drive.GitResult;
import com.sodol.git_warp_drive.Warp;
import com.sodol.git_warp_drive.command.AddCommand;
import com.sodol.git_warp_drive.command.CommitCommand;
import com.sodol.git_warp_drive.command.PushCommand;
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
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.MessageBox;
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

    /** Default commit message for the per-file Quick push action. */
    private static final String QUICK_PUSH_MESSAGE = "Quick push";

    /** The currently selected repository directory. Null means none selected yet. */
    @DS_ORM
    private Path repoPath;

    private Text repoPathField;
    private Label branchLabel;
    private Tree statusTree;

    /** Dark blue for changed (tracked-modified) files. */
    private Color changedColor;
    /** Dark red for untracked (new, not in repo) files. */
    private Color untrackedColor;

    /** Most recent parsed status, for whole-group operations. */
    private GitStatus lastStatus;

    /** Which status group a tree row belongs to. */
    private enum Group { STAGED, CHANGED, UNTRACKED }

    /** Marker stored on each tree row. {@code path} is null for a group node. */
    private record RowTag(Group group, String path) {
    }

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
        createStatusContextMenu();

        // Row colors (native resources — disposed with the frame).
        changedColor = new Color(getDisplay(), 0, 0, 160);     // dark blue
        untrackedColor = new Color(getDisplay(), 160, 0, 0);   // dark red
        addDisposeListener(e -> disposeColors());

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
    // Context menu
    // =========================================================================

    /**
     * Context menu on the status tree. Items are rebuilt each time the menu shows,
     * based on the selected row's {@link RowTag}:
     * <ul>
     *   <li>Untracked file → "Add to git"</li>
     *   <li>Untracked group → "Add all"</li>
     *   <li>Changed file → "Quick push"</li>
     *   <li>Changed group → "Quick push all"</li>
     * </ul>
     * Staged rows and the clean node get no items.
     */
    private void createStatusContextMenu() {
        Menu menu = new Menu(statusTree);
        menu.addListener(SWT.Show, e -> rebuildContextMenu(menu));
        statusTree.setMenu(menu);
    }

    private void rebuildContextMenu(Menu menu) {
        for (MenuItem item : menu.getItems()) {
            item.dispose();
        }

        RowTag tag = selectedTag();
        if (tag == null) {
            return;
        }
        boolean isGroup = tag.path() == null;

        if (tag.group() == Group.UNTRACKED) {
            if (isGroup) {
                addMenuItem(menu, "Add all", this::onAddAll);
            } else {
                addMenuItem(menu, "Add to git", this::onAddFile);
            }
        } else if (tag.group() == Group.CHANGED) {
            if (isGroup) {
                addMenuItem(menu, "Quick push all", this::onQuickPushAll);
            } else {
                addMenuItem(menu, "Quick push", this::onQuickPushFile);
            }
        }
    }

    private void addMenuItem(Menu menu, String text, Runnable handler) {
        MenuItem item = new MenuItem(menu, SWT.PUSH);
        item.setText(text);
        item.addListener(SWT.Selection, e -> handler.run());
    }

    /** The tag of the selected row, or null if nothing taggable is selected. */
    private RowTag selectedTag() {
        TreeItem[] sel = statusTree.getSelection();
        if (sel.length == 0) {
            return null;
        }
        Object data = sel[0].getData();
        return data instanceof RowTag rt ? rt : null;
    }

    // =========================================================================
    // Actions
    // =========================================================================

    private void onAddFile() {
        RowTag tag = selectedTag();
        if (tag == null || tag.path() == null || repoPath == null) {
            return;
        }
        addPaths(List.of(tag.path()));
    }

    private void onAddAll() {
        if (lastStatus == null || repoPath == null) {
            return;
        }
        List<String> paths = lastStatus.untracked().stream().map(GitStatus.Entry::path).toList();
        if (!paths.isEmpty()) {
            addPaths(paths);
        }
    }

    private void onQuickPushFile() {
        RowTag tag = selectedTag();
        if (tag == null || tag.path() == null || repoPath == null) {
            return;
        }
        quickPush(List.of(tag.path()));
    }

    private void onQuickPushAll() {
        if (lastStatus == null || repoPath == null) {
            return;
        }
        List<String> paths = lastStatus.changed().stream().map(GitStatus.Entry::path).toList();
        if (!paths.isEmpty()) {
            quickPush(paths);
        }
    }

    /** Stage the given paths (git add), then refresh. */
    private void addPaths(List<String> relPaths) {
        Path repo = repoPath;
        log.info("Add {} path(s) in {}", relPaths.size(), repo);
        DSThread worker = new DSThread(this, () -> runAdd(repo, relPaths), "git add");
        worker.start();
    }

    /** Add the given paths, commit only them, then push; then refresh. */
    private void quickPush(List<String> relPaths) {
        Path repo = repoPath;
        log.info("Quick push {} path(s) in {}", relPaths.size(), repo);
        DSThread worker = new DSThread(this, () -> runQuickPush(repo, relPaths), "quick push");
        worker.start();
    }

    /** Runs on the worker thread. */
    private void runAdd(Path repo, List<String> relPaths) {
        Warp warp = getOwnerSubapp().getWarp();
        try {
            AddCommand add = new AddCommand().workingDirectoryRaw(repo.toString());
            for (String rel : relPaths) {
                add.path(Path.of(rel));
            }
            warp.execute(add).assertSuccess();

            log.info("Add succeeded: {} path(s)", relPaths.size());
            postStatusRefresh();

        } catch (Exception ex) {
            log.error("Add failed in {}", repo, ex);
            postError("Add failed", ex.getMessage());
        }
    }

    /** Runs on the worker thread: add the paths, commit only them, push. */
    private void runQuickPush(Path repo, List<String> relPaths) {
        Warp warp = getOwnerSubapp().getWarp();
        try {
            AddCommand add = new AddCommand().workingDirectoryRaw(repo.toString());
            CommitCommand commit = new CommitCommand()
                    .message(QUICK_PUSH_MESSAGE)
                    .workingDirectoryRaw(repo.toString());
            for (String rel : relPaths) {
                add.path(Path.of(rel));
                commit.path(Path.of(rel));
            }

            warp.execute(add).assertSuccess();
            warp.execute(commit).assertSuccess();
            warp.execute(new PushCommand().workingDirectoryRaw(repo.toString())).assertSuccess();

            log.info("Quick push succeeded: {} path(s)", relPaths.size());
            postStatusRefresh();

        } catch (Exception ex) {
            log.error("Quick push failed in {}", repo, ex);
            postError("Quick push failed", ex.getMessage());
        }
    }

    private void postStatusRefresh() {
        runOnUi(this::refreshStatus);
    }

    private void postError(String title, String message) {
        runOnUi(() -> {
            MessageBox mb = new MessageBox(getShell(), SWT.ICON_ERROR | SWT.OK);
            mb.setText(title);
            mb.setMessage(title + ":\n\n" + message);
            mb.open();
            refreshStatus();
        });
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
        this.lastStatus = status;
        setBranchText(formatBranch(status));
        clearTree();

        if (status.isClean()) {
            TreeItem clean = new TreeItem(statusTree, SWT.NONE);
            clean.setText("Working tree clean");
            return;
        }

        addGroup("Staged", Group.STAGED, status.staged(), null);                  // default foreground
        addGroup("Changed", Group.CHANGED, status.changed(), changedColor);       // dark blue
        addGroup("Untracked", Group.UNTRACKED, status.untracked(), untrackedColor); // dark red
    }

    private void addGroup(String name, Group group, List<GitStatus.Entry> entries, Color fileColor) {
        if (entries.isEmpty()) {
            return;
        }
        TreeItem groupItem = new TreeItem(statusTree, SWT.NONE);
        groupItem.setText(name + " (" + entries.size() + ")");
        // Tag the group node so the context menu can act on the whole group.
        groupItem.setData(new RowTag(group, null));
        for (GitStatus.Entry entry : entries) {
            TreeItem item = new TreeItem(groupItem, SWT.NONE);
            item.setText(entry.code() + "  " + entry.path());
            if (fileColor != null) {
                item.setForeground(fileColor);
            }
            // Tag the file row with its group + repo-relative path.
            item.setData(new RowTag(group, entry.path()));
        }
        groupItem.setExpanded(true);
    }

    private void disposeColors() {
        if (changedColor != null && !changedColor.isDisposed()) {
            changedColor.dispose();
        }
        if (untrackedColor != null && !untrackedColor.isDisposed()) {
            untrackedColor.dispose();
        }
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
