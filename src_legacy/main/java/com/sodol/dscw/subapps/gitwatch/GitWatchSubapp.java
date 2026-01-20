package com.sodol.dscw.subapps.gitwatch;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.infra.SandboxRegistryAllAllowed;
import com.sodol.git_warp_drive.Warp;
import com.sodol.git_warp_drive.executor.GitExecutorConfig;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * GitWatch subapp - auto-commits changes across watched repositories.
 *
 * Features:
 * - Background polling service
 * - Debounced auto-commit
 * - Per-repo pause control
 * - Operation log with persistence
 */
public class GitWatchSubapp implements Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Shared settings ID for subapp-wide configuration. */
    private static final String SHARED_ID = "GitWatchSubapp:shared";

    private static final int DEFAULT_LOG_RETENTION_DAYS = 7;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private GitWatchFrame frame;
    private Button toolbarButton;
    private MenuItem menuItem;
    private Warp warp;
    private GitWatchService service;

    // Status bar components
    private Composite statusWidget;
    private Label statusIcon;
    private Color colorActive;
    private Color colorBusy;
    private Color colorPaused;

    // Settings
    private GitWatchSubappSettings subappSettings;

    protected final App app;

    public App getApp() {
        return app;
    }

    public GitWatchSubapp(App app) {
        // Empty - initialization in init()
        this.app = app;
    }

    @Override
    public void initSubapp() {
        subappSettings = AppSettings2.load(new GitWatchSubappSettings());

        initWarp();
        createFrame();  // Create frame early - needed for thread ownership in service
        initService();
        createToolbarButton();
        createMenuItem();
        createStatusBarWidget();

        // Restore pause state from settings
        service.setGlobalPaused(subappSettings.isGlobalPaused());

        // Start service
        service.start();

        log.debug("GitWatchSubapp initialized");
    }

    private void initWarp() {
        GitExecutorConfig config = GitExecutorConfig.builder()
            .gitExecutable("git")
            .pathSandbox(new SandboxRegistryAllAllowed())
            .build();
        warp = new Warp(config);
    }

    private void initService() {
        Path dbFile = this.getApp().getWorkingDirectory().resolve("data_runtime/gitwatch_ops.db");
        service = new GitWatchService(warp, dbFile, frame, App.TIMESTAMP_FORMAT);
        service.setActivityCallbacks(
            this::onActivityStart,
            this::onActivityEnd
        );
        service.setPollCallbacks(
            this::onPollStart,
            this::onPollEnd
        );
        service.setOpListener(this::onNewOperation);

        // Load repos from settings into service
        service.setRepos(loadReposFromSettings());

        // Load operations with default retention (persistence removed)
        service.loadOps(DEFAULT_LOG_RETENTION_DAYS);
    }

    // =========================================================================
    // UI Registration
    // =========================================================================

    private void createToolbarButton() {
        Composite section = this.getApp().getToolbar().getSection(0);
        toolbarButton = new Button(section, SWT.PUSH | SWT.FLAT);
        toolbarButton.setText("W");
        toolbarButton.setToolTipText("Git Watch (Ctrl+Shift+W)");
        toolbarButton.addListener(SWT.Selection, e -> showOrCreate());
        this.getApp().getToolbar().layout(true);
        log.debug("Added GitWatch button to toolbar");
    }

    private void createMenuItem() {
        Menu newMenu = this.getApp().getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("Git &Watch\tCtrl+Shift+W");
        menuItem.setAccelerator(SWT.CTRL | SWT.SHIFT | 'W');
        menuItem.addListener(SWT.Selection, e -> showOrCreate());
        log.debug("Added GitWatch menu item");
    }

    private void createStatusBarWidget() {
        Display display = this.getApp().getDisplay();
        colorActive = new Color(display, 0, 180, 0);    // Green
        colorBusy = new Color(display, 220, 180, 0);    // Yellow
        colorPaused = new Color(display, 128, 128, 128); // Gray

        DSBaseAppStatusBar statusBar = this.getApp().getStatusBar();
        statusWidget = statusBar.addWidget("gitwatch");

        statusIcon = new Label(statusWidget, SWT.NONE);
        statusIcon.setText("●W");
        statusIcon.setForeground(colorActive);
        statusIcon.setToolTipText("GitWatch active");

        statusWidget.getParent().layout(true);
        updateStatusBar();
    }

    private void updateStatusBar() {
        if (statusIcon == null || statusIcon.isDisposed()) return;

        Display.getDefault().asyncExec(() -> {
            if (statusIcon.isDisposed()) return;

            if (service.isGlobalPaused()) {
                statusIcon.setForeground(colorPaused);
                statusIcon.setToolTipText("GitWatch paused");
            } else {
                statusIcon.setForeground(colorActive);
                statusIcon.setToolTipText("GitWatch active");
            }
        });
    }

    private void onActivityStart() {
        Display.getDefault().asyncExec(() -> {
            if (statusIcon != null && !statusIcon.isDisposed()) {
                statusIcon.setForeground(colorBusy);
            }
        });
    }

    private void onActivityEnd() {
        Display.getDefault().asyncExec(() -> {
            if (statusIcon != null && !statusIcon.isDisposed()) {
                statusIcon.setForeground(service.isGlobalPaused() ? colorPaused : colorActive);
            }
        });
    }

    private void onPollStart() {
        // Notify frame for indicator pulse
        if (frame != null && !frame.isDisposed()) {
            frame.onPollStart();
        }
    }

    private void onPollEnd() {
        // Notify frame for indicator pulse
        if (frame != null && !frame.isDisposed()) {
            frame.onPollEnd();
        }
    }

    private void onNewOperation(OpRecord op) {
        // Notify frame if open
        if (frame != null && !frame.isDisposed()) {
            Display.getDefault().asyncExec(() -> {
                if (frame != null && !frame.isDisposed()) {
                    frame.onNewOperation(op);
                }
            });
        }
    }

    // =========================================================================
    // Frame Management
    // =========================================================================

    public GitWatchFrame showOrCreate() {
        if (frame != null && !frame.isDisposed()) {
            this.getApp().getFrameManager().showAndActivate(frame.getId());
            return frame;
        }
        return createFrame();
    }

    private GitWatchFrame createFrame() {
        FrameManager fm = this.getApp().getFrameManager();

        frame = new GitWatchFrame(this);
        fm.register(frame);
        frame.restorePinnedState(true);

        fm.route(frame.getId(), frame.getDefaultPanel(), false);  // Startup - don't save

        log.info("Created GitWatch frame: {}", frame.getId());
        return frame;
    }

    // =========================================================================
    // Service Access
    // =========================================================================

    public GitWatchService getService() {
        return service;
    }

    public Warp getWarp() {
        return warp;
    }

    // =========================================================================
    // Pause Control
    // =========================================================================

    public void setGlobalPaused(boolean paused) {
        service.setGlobalPaused(paused);
        subappSettings.setGlobalPaused(paused);
        AppSettings2.save(subappSettings);
        updateStatusBar();
    }

    public boolean isGlobalPaused() {
        return service.isGlobalPaused();
    }

    // =========================================================================
    // Repo Management
    // =========================================================================

    /**
     * Get repos from the service.
     */
    public List<WatchedRepo> getRepos() {
        return service.getRepos();
    }

    /**
     * Load repos from persistent settings.
     */
    private List<WatchedRepo> loadReposFromSettings() {
        GitWatchReposSettings settings = new GitWatchReposSettings();
        AppSettings2.load(settings);
        List<WatchedRepo> result = new ArrayList<>();
        for (GitWatchRepoRow row : settings.getRows()) {
            result.add(row.toWatchedRepo());
        }
        log.debug("Loaded {} repos from settings", result.size());
        return result;
    }

    /**
     * Save repos to persistent settings.
     */
    private void saveReposToSettings() {
        List<WatchedRepo> repos = service.getRepos();
        GitWatchReposSettings settings = new GitWatchReposSettings();
        List<GitWatchRepoRow> rows = new ArrayList<>();
        for (WatchedRepo repo : repos) {
            rows.add(new GitWatchRepoRow(repo));
        }
        settings.setRows(rows);
        AppSettings2.save(settings);
        log.debug("Saved {} repos to settings", repos.size());
    }

    public void addRepo(WatchedRepo repo) {
        service.addRepo(repo);
        saveReposToSettings();
    }

    public void removeRepo(Path path) {
        service.removeRepo(path);
        saveReposToSettings();
    }

    public void updateRepo(WatchedRepo updated) {
        service.updateRepo(updated);
        saveReposToSettings();
    }

    // JSON helper class for serialization
    private static class RepoJson {
        public String path;
        public String name;
        public int pollIntervalMs;
        public int debounceMs;
        public boolean paused;
    }

    // =========================================================================
    // Subapp Interface
    // =========================================================================

    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        return createFrame();
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        if (frame != null && !frame.isDisposed() && frame.getId().equals(frameId)) {
            return frame;
        }
        return null;
    }

    @Override
    public void onFrameClosed(ContentFrame closedFrame) {
        if (closedFrame == frame) {
            frame = null;
            log.debug("GitWatch frame closed");
        }
    }

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        return null;  // No options for now
    }

    @Override
    public boolean canCreateNew() {
        return true;
    }

    @Override
    public String getMenuLabel() {
        return "Git Watch";
    }

    // =========================================================================
    // Settings
    // =========================================================================

    public GitWatchSubappSettings getSubappSettings() {
        return subappSettings;
    }

    @Override
    public void saveSubapp() {
        if (subappSettings != null) {
            AppSettings2.save(subappSettings);
        }
    }

    @Override
    public void stopSubapp() {
        log.debug("Stopping GitWatchSubapp");

        // Stop service
        if (service != null) {
            service.stop();
        }

        // Close frame
        if (frame != null && !frame.isDisposed()) {
            this.getApp().getFrameManager().removeFrame(frame);
        }
        frame = null;

        // Remove toolbar button
        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            this.getApp().getToolbar().layout(true);
        }

        // Remove menu item
        if (menuItem != null && !menuItem.isDisposed()) {
            menuItem.dispose();
            menuItem = null;
        }

        // Remove status bar widget
        if (statusWidget != null && !statusWidget.isDisposed()) {
            Composite parent = statusWidget.getParent();
            statusWidget.dispose();
            if (parent != null && !parent.isDisposed()) {
                parent.layout(true);
            }
        }

        // Dispose colors
        if (colorActive != null && !colorActive.isDisposed()) colorActive.dispose();
        if (colorBusy != null && !colorBusy.isDisposed()) colorBusy.dispose();
        if (colorPaused != null && !colorPaused.isDisposed()) colorPaused.dispose();

        log.info("GitWatchSubapp stopped");
    }
}
