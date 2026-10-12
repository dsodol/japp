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

import java.awt.Desktop;
import java.io.File;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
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

    /** The currently selected repository directory. Null means none selected yet.
     *  Volatile: written on the UI thread, read by the poll worker. */
    @DS_ORM
    private volatile Path repoPath;

    private Text repoPathField;
    private Label branchLabel;
    private Tree statusTree;

    // Context-menu items, created once and enabled per right-clicked row.
    private MenuItem addToGitItem;
    private MenuItem addAllItem;
    private MenuItem quickPushItem;
    private MenuItem quickPushAllItem;
    private MenuItem deleteUntrackedItem;
    /** Tag of the row right-clicked, captured at MenuDetect. The action handlers use
     *  this rather than the tree selection, which the 1s poll refresh would clear. */
    private RowTag contextRowTag;
    /** Untracked paths the Delete item will act on, captured when the menu is shown. */
    private List<String> contextUntrackedPaths = List.of();

    /** Dark blue for changed (tracked-modified) files. */
    private Color changedColor;
    /** Dark red for untracked (new, not in repo) files. */
    private Color untrackedColor;

    /** Most recent parsed status, for whole-group operations. */
    private GitStatus lastStatus;

    /** Single long-lived poll worker; runs only while the frame is visible. */
    private DSThread pollThread;
    /** Loop guard for the poll worker. Volatile: written on UI thread, read on worker. */
    private volatile boolean polling;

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

        // MULTI so several untracked files can be deleted in one go. Everything else in this
        // frame acts on one row, and the selection is preserved across poll refreshes.
        statusTree = new Tree(content, SWT.BORDER | SWT.MULTI);
        statusTree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        createStatusContextMenu();

        // Row colors (native resources — disposed with the frame).
        changedColor = new Color(getDisplay(), 0, 0, 160);     // dark blue
        untrackedColor = new Color(getDisplay(), 160, 0, 0);   // dark red
        addDisposeListener(e -> {
            stopAutoRefresh();
            disposeColors();
        });

        // Render whatever repoPath currently holds. For a restored pinned frame,
        // loadPersistenceSuffix runs after createContent and triggers a refresh.
        updateRepoDisplay();
        // A frame built hidden - startup parks them in staging - is left to the poll, which runs
        // status as its first iteration once the frame is shown; running git now is work thrown
        // away. With no repository there is no git to run and the frame still needs its text.
        if (repoPath == null || getFrameState().isVisible()) {
            refreshStatus();
        }

        layout(true);
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        if (t.becameVisible()) {
            // The poll loop runs status immediately on its first iteration.
            startAutoRefresh();
        }
        if (t.becameHidden()) {
            stopAutoRefresh();
        }
    }

    // =========================================================================
    // Auto-refresh (single poll worker, only while the frame is visible)
    // =========================================================================

    /**
     * Start the poll worker if not already running. One long-lived thread loops:
     * run status, sleep the configured interval, repeat — until stopped or disposed.
     * This avoids spawning a fresh thread per poll.
     */
    private void startAutoRefresh() {
        if (polling) {
            return;
        }
        polling = true;
        pollThread = new DSThread(this, this::pollLoop, "git status poll");
        pollThread.start();
    }

    /** Stop the poll worker; interrupt so a sleeping loop wakes and exits at once. */
    private void stopAutoRefresh() {
        polling = false;
        if (pollThread != null) {
            pollThread.interrupt();
            pollThread = null;
        }
    }

    /** Runs on the poll worker thread. */
    private void pollLoop() {
        while (polling && !isDisposed()) {
            Path repo = repoPath;
            // Still visible: restoring the layout hands each tab the foreground for a moment as
            // the next one is added, and this worker starts inside that moment. Reading the state
            // here keeps git from being started for a frame that has already gone to the back.
            if (repo != null && getFrameState().isVisible()) {
                runStatusOnce(repo, false);  // poll: do not log read-only ops
            }
            try {
                Thread.sleep(getOwnerSubapp().getAutoRefreshMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;  // stopAutoRefresh interrupted us
            }
        }
    }

    // =========================================================================
    // Context menu
    // =========================================================================

    /**
     * Context menu on the status tree. The four possible items are created ONCE here
     * with permanent Selection listeners; {@code onMenuDetect} selects the right-clicked
     * row and shows only the item appropriate for that row:
     * <ul>
     *   <li>Untracked file → "Add to git"</li>
     *   <li>Untracked group → "Add all"</li>
     *   <li>Changed file → "Quick push"</li>
     *   <li>Changed group → "Quick push all"</li>
     *   <li>One or more untracked files selected → "Delete file(s)"</li>
     * </ul>
     * Building items once (rather than rebuilding on each show) keeps each item's
     * Selection listener intact, so clicking always fires.
     */
    private void createStatusContextMenu() {
        Menu menu = new Menu(statusTree);
        statusTree.setMenu(menu);

        addToGitItem = addMenuItem(menu, "Add to git", this::onAddFile);
        addAllItem = addMenuItem(menu, "Add all", this::onAddAll);
        quickPushItem = addMenuItem(menu, "Quick push", this::onQuickPushFile);
        quickPushAllItem = addMenuItem(menu, "Quick push all", this::onQuickPushAll);
        new MenuItem(menu, SWT.SEPARATOR);
        deleteUntrackedItem = addMenuItem(menu, "Delete file...", this::onDeleteUntracked);

        statusTree.addListener(SWT.MenuDetect, e -> onMenuDetect(e.x, e.y));
    }

    private MenuItem addMenuItem(Menu menu, String text, Runnable handler) {
        MenuItem item = new MenuItem(menu, SWT.PUSH);
        item.setText(text);
        item.addListener(SWT.Selection, e -> {
            log.debug("Menu item clicked: {}", text);
            handler.run();
        });
        return item;
    }

    /**
     * Select the right-clicked row and set which menu items are visible for it.
     * Returns whether any item is visible (SWT still shows an empty menu otherwise,
     * but with all items hidden it appears as nothing).
     */
    private void onMenuDetect(int screenX, int screenY) {
        // Default: hide everything, forget any prior right-clicked row.
        contextRowTag = null;
        contextUntrackedPaths = List.of();
        addToGitItem.setEnabled(false);
        addAllItem.setEnabled(false);
        quickPushItem.setEnabled(false);
        quickPushAllItem.setEnabled(false);
        deleteUntrackedItem.setEnabled(false);

        org.eclipse.swt.graphics.Point local = statusTree.toControl(screenX, screenY);
        TreeItem row = statusTree.getItem(local);
        if (row == null) {
            statusTree.deselectAll();
            log.debug("Right-click on empty area (no row)");
            return;
        }
        // Only collapse to the clicked row when it is outside the current selection. Right-clicking
        // one of several selected rows must keep the rest, or the multi-file delete is unreachable.
        if (!isSelected(row)) {
            statusTree.setSelection(row);
        }

        Object data = row.getData();
        log.debug("Right-click on row: text='{}', tag={}", row.getText(), data);
        if (!(data instanceof RowTag tag)) {
            return;
        }
        // Capture now — a poll refresh may rebuild the tree before the click lands.
        contextRowTag = tag;
        boolean isGroup = tag.path() == null;

        if (tag.group() == Group.UNTRACKED) {
            addAllItem.setEnabled(isGroup);
            addToGitItem.setEnabled(!isGroup);
        } else {
            // STAGED or CHANGED — both are commit-and-pushable via Quick push.
            quickPushAllItem.setEnabled(isGroup);
            quickPushItem.setEnabled(!isGroup);
        }

        // Capture now, for the same reason as contextRowTag: a poll refresh may rebuild the
        // tree, and with it the selection, between this menu appearing and the click landing.
        contextUntrackedPaths = selectedUntrackedPaths();
        deleteUntrackedItem.setEnabled(!contextUntrackedPaths.isEmpty());
        deleteUntrackedItem.setText(contextUntrackedPaths.size() > 1
                ? "Delete " + contextUntrackedPaths.size() + " files..."
                : "Delete file...");
    }

    private boolean isSelected(TreeItem row) {
        for (TreeItem item : statusTree.getSelection()) {
            if (item == row) {
                return true;
            }
        }
        return false;
    }

    /**
     * The selected rows as untracked file paths — but only when EVERY selected row is an untracked
     * file, otherwise an empty list. A mixed selection returns nothing rather than a subset: the
     * menu says how many files it is about to delete, and that count has to match what is highlighted.
     */
    private List<String> selectedUntrackedPaths() {
        TreeItem[] selection = statusTree.getSelection();
        if (selection.length == 0) {
            return List.of();
        }
        List<String> paths = new ArrayList<>(selection.length);
        for (TreeItem item : selection) {
            RowTag tag = rowTagOf(item);
            if (tag == null || tag.group() != Group.UNTRACKED || tag.path() == null) {
                return List.of();
            }
            paths.add(tag.path());
        }
        return paths;
    }

    // =========================================================================
    // Actions
    // =========================================================================

    private void onAddFile() {
        RowTag tag = contextRowTag;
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
        RowTag tag = contextRowTag;
        if (tag == null || tag.path() == null || repoPath == null) {
            return;
        }
        quickPush(List.of(tag.path()));
    }

    private void onQuickPushAll() {
        RowTag tag = contextRowTag;
        if (lastStatus == null || repoPath == null || tag == null) {
            return;
        }
        // Push the group that was right-clicked: Staged or Changed.
        List<GitStatus.Entry> entries = tag.group() == Group.STAGED
                ? lastStatus.staged() : lastStatus.changed();
        List<String> paths = entries.stream().map(GitStatus.Entry::path).toList();
        if (!paths.isEmpty()) {
            quickPush(paths);
        }
    }

    /**
     * Delete the untracked files captured when the menu was shown, after confirming.
     *
     * <p>Only untracked files are ever offered: they are by definition unknown to git, so nothing
     * here can be recovered with {@code git checkout}. The Recycle Bin is the only safety net,
     * hence the confirmation and the trip through {@link Desktop}.
     */
    private void onDeleteUntracked() {
        List<String> relPaths = contextUntrackedPaths;
        Path repo = repoPath;
        if (relPaths.isEmpty() || repo == null) {
            return;
        }

        boolean toTrash = trashAvailable();
        String verb = toTrash ? "Move to the Recycle Bin" : "Permanently delete";
        String message = relPaths.size() == 1
                ? verb + " '" + relPaths.get(0) + "'?"
                : verb + " these " + relPaths.size() + " untracked files?\n\n" + previewOf(relPaths);
        if (!toTrash) {
            message += "\nThis cannot be undone.";
        }

        MessageBox confirm = new MessageBox(getShell(), SWT.ICON_WARNING | SWT.YES | SWT.NO);
        confirm.setText("Delete untracked");
        confirm.setMessage(message);
        if (confirm.open() != SWT.YES) {
            log.debug("Delete cancelled for {} path(s)", relPaths.size());
            return;
        }

        log.info("Delete {} untracked path(s) in {}", relPaths.size(), repo);
        DSThread worker = new DSThread(this, () -> runDelete(repo, relPaths), "delete untracked");
        worker.start();
    }

    /** First few paths for the confirmation box; a long list is unreadable in a MessageBox. */
    private String previewOf(List<String> relPaths) {
        int shown = Math.min(relPaths.size(), 10);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < shown; i++) {
            sb.append(relPaths.get(i)).append('\n');
        }
        if (relPaths.size() > shown) {
            sb.append("... and ").append(relPaths.size() - shown).append(" more\n");
        }
        return sb.toString();
    }

    private boolean trashAvailable() {
        return Desktop.isDesktopSupported()
                && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH);
    }

    /** Runs on the worker thread: delete each file, then refresh whatever survived. */
    private void runDelete(Path repo, List<String> relPaths) {
        boolean toTrash = trashAvailable();
        List<String> failed = new ArrayList<>();

        for (String rel : relPaths) {
            File file = repo.resolve(rel).toFile();
            try {
                // moveToTrash throws rather than returning false when the file has already gone.
                boolean ok = toTrash ? Desktop.getDesktop().moveToTrash(file) : file.delete();
                if (!ok) {
                    failed.add(rel);
                }
            } catch (RuntimeException ex) {
                log.error("Delete failed for {}: {}", file, ex.getMessage());
                failed.add(rel);
            }
        }

        log.info("Deleted {} of {} untracked path(s) in {}",
                relPaths.size() - failed.size(), relPaths.size(), repo);
        postStatusRefresh();

        if (!failed.isEmpty()) {
            postError("Delete failed", "Could not delete:\n" + String.join("\n", failed));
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
     * One-shot status refresh on its own worker thread, for infrequent triggers
     * (Refresh button, repo selection, after an add/quick push). The periodic poll
     * uses the long-lived loop in {@link #pollLoop()}, not this.
     */
    private void refreshStatus() {
        if (repoPath == null) {
            setBranchText("No repository selected.");
            clearTree();
            return;
        }
        Path repo = repoPath;
        if (lastStatus == null) {
            setBranchText("Loading...");
        }
        DSThread worker = new DSThread(this, () -> runStatusOnce(repo, true), "git status");
        worker.start();
    }

    /**
     * Runs rev-parse + status and posts the result. Safe to call on any worker thread.
     *
     * @param logReadOnly false to suppress execution logging (used by the poll)
     */
    private void runStatusOnce(Path repo, boolean logReadOnly) {
        Warp warp = getOwnerSubapp().getWarp();
        try {
            GitResult check = warp.execute(new RevParseCommand()
                    .checkInsideWorkTree()
                    .workingDirectoryRaw(repo.toString()), logReadOnly);
            if (!check.isSuccess() || !check.stdout().trim().equals("true")) {
                postNotARepo();
                return;
            }

            GitResult status = warp.execute(new StatusCommand()
                    .porcelain()
                    .branch()
                    .untrackedFiles()
                    .workingDirectoryRaw(repo.toString()), logReadOnly);
            if (!status.isSuccess()) {
                postError(status.stderr().isBlank() ? status.stdout() : status.stderr());
                return;
            }

            GitStatus parsed = GitStatus.parse(status.stdoutLines());
            postStatus(parsed);

        } catch (Exception e) {
            // stopAutoRefresh interrupted a poll mid-command (Warp restores the flag).
            // Not a failure: the frame just went hidden, so don't log an error or blank the view.
            if (Thread.currentThread().isInterrupted()) {
                log.debug("git status interrupted for {}", repo);
                return;
            }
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

    /**
     * Runs on the UI thread. Updates the tree IN PLACE to match the new status —
     * the tree is never wiped, so selection, expansion and the open context menu's
     * row survive a poll. Only rows that actually changed are touched.
     */
    private void applyStatus(GitStatus status) {
        this.lastStatus = status;
        setBranchText(formatBranch(status));

        // Remember the selected rows' identities so we can restore them after reconciling.
        List<RowTag> selected = currentSelectionTags();
        // Remember the viewport's top row so reconciling doesn't shift the scroll.
        RowTag top = rowTagOf(statusTree.getTopItem());

        if (status.isClean()) {
            showCleanNode();
        } else {
            removeCleanNode();
            reconcileGroup("Staged", Group.STAGED, status.staged(), null);
            reconcileGroup("Changed", Group.CHANGED, status.changed(), changedColor);
            reconcileGroup("Untracked", Group.UNTRACKED, status.untracked(), untrackedColor);
            orderGroups();
        }

        restoreSelection(selected);
        restoreTopItem(top);
    }

    /** The RowTags of the currently selected tree rows; empty if nothing identifiable is selected. */
    private List<RowTag> currentSelectionTags() {
        List<RowTag> tags = new ArrayList<>();
        for (TreeItem item : statusTree.getSelection()) {
            RowTag tag = rowTagOf(item);
            if (tag != null) {
                tags.add(tag);
            }
        }
        return tags;
    }

    /** The RowTag of the given row, or null (group-less rows like the clean node have none). */
    private RowTag rowTagOf(TreeItem item) {
        if (item == null || item.isDisposed()) {
            return null;
        }
        return item.getData() instanceof RowTag rt ? rt : null;
    }

    /**
     * Re-select the rows matching the given tags, whichever still exist. Uses {@code select},
     * not {@code setSelection} — the latter scrolls the row into view, which would
     * snap the viewport back to the selection on every poll refresh.
     */
    private void restoreSelection(List<RowTag> tags) {
        if (tags.isEmpty()) {
            return;
        }
        statusTree.deselectAll();
        for (RowTag tag : tags) {
            TreeItem match = findRow(tag);
            if (match != null) {
                statusTree.select(match);
            }
        }
    }

    /** Re-pin the viewport to the row that was on top, if it still exists. */
    private void restoreTopItem(RowTag tag) {
        if (tag == null) {
            return;
        }
        TreeItem match = findRow(tag);
        if (match != null) {
            statusTree.setTopItem(match);
        }
    }

    private TreeItem findRow(RowTag tag) {
        for (TreeItem group : statusTree.getItems()) {
            if (tag.equals(group.getData())) {
                return group;
            }
            for (TreeItem child : group.getItems()) {
                if (tag.equals(child.getData())) {
                    return child;
                }
            }
        }
        return null;
    }

    // ---- Clean node ----

    private void showCleanNode() {
        // Remove the group nodes (if any), show a single clean node.
        for (TreeItem item : statusTree.getItems()) {
            if (item.getData() instanceof RowTag) {
                item.dispose();
            }
        }
        if (findCleanNode() == null) {
            TreeItem clean = new TreeItem(statusTree, SWT.NONE);
            clean.setText("Working tree clean");
            // no RowTag — not actionable
        }
    }

    private void removeCleanNode() {
        TreeItem clean = findCleanNode();
        if (clean != null) {
            clean.dispose();
        }
    }

    private TreeItem findCleanNode() {
        for (TreeItem item : statusTree.getItems()) {
            if (item.getData() == null) {
                return item;
            }
        }
        return null;
    }

    // ---- Group reconciliation ----

    /** Find the existing group node for a group, or null. */
    private TreeItem findGroupNode(Group group) {
        for (TreeItem item : statusTree.getItems()) {
            if (item.getData() instanceof RowTag rt && rt.group() == group && rt.path() == null) {
                return item;
            }
        }
        return null;
    }

    /**
     * Reconcile one group's node and its file children to match {@code entries}.
     * Empty group → node removed. Otherwise the node is created if missing, its
     * label updated, and children added/updated/removed by path — untouched rows stay.
     */
    private void reconcileGroup(String name, Group group, List<GitStatus.Entry> entries, Color fileColor) {
        TreeItem groupItem = findGroupNode(group);

        if (entries.isEmpty()) {
            if (groupItem != null) {
                groupItem.dispose();
            }
            return;
        }

        boolean expanded;
        if (groupItem == null) {
            groupItem = new TreeItem(statusTree, SWT.NONE);
            groupItem.setData(new RowTag(group, null));
            expanded = true;  // new groups default to expanded
        } else {
            // Preserve the user's expand/collapse choice across the reconcile.
            expanded = groupItem.getExpanded();
        }
        groupItem.setText(name + " (" + entries.size() + ")");

        // Index existing child rows by path.
        java.util.Map<String, TreeItem> existing = new java.util.HashMap<>();
        for (TreeItem child : groupItem.getItems()) {
            if (child.getData() instanceof RowTag rt && rt.path() != null) {
                existing.put(rt.path(), child);
            }
        }

        java.util.Set<String> wanted = new java.util.HashSet<>();
        for (GitStatus.Entry entry : entries) {
            wanted.add(entry.path());
            String label = entry.code() + "  " + entry.path();
            TreeItem child = existing.get(entry.path());
            if (child == null) {
                child = new TreeItem(groupItem, SWT.NONE);
                child.setData(new RowTag(group, entry.path()));
            }
            if (!label.equals(child.getText())) {
                child.setText(label);  // code may have changed (e.g. M -> MM)
            }
            if (fileColor != null) {
                child.setForeground(fileColor);
            }
        }

        // Remove children no longer present.
        for (java.util.Map.Entry<String, TreeItem> e : existing.entrySet()) {
            if (!wanted.contains(e.getKey())) {
                e.getValue().dispose();
            }
        }

        // Re-assert expansion: adding/removing children can reset the node's state.
        groupItem.setExpanded(expanded);
    }

    /** Keep group nodes in a stable order: Staged, Changed, Untracked. */
    private void orderGroups() {
        // SWT Tree has no reorder API; order is creation order. Since groups are only
        // created when first non-empty and disposed when empty, a group that reappears
        // lands at the end. Acceptable: the three groups are clearly labeled. (No-op.)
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
