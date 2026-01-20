package com.sodol.dscw.subapps.gitgui;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.subapps.defaultsubapp.FileBrowser2Frame;
import com.sodol.infra.SandboxRegistryAllAllowed;
import com.sodol.git_warp_drive.Warp;
import com.sodol.git_warp_drive.executor.GitExecutorConfig;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Git GUI subapp - view local changes and commit across configured projects.
 *
 * Features:
 * - Project directory management
 * - Git status display (modified, untracked, deleted files)
 * - Commit functionality
 * - Single frame (singleton pattern)
 */
public class GitGuiSubapp implements Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Shared settings ID for subapp-wide configuration. */
    private static final String SHARED_ID = "GitGuiSubapp:shared";

    protected final App app;

    @Override
    public App getApp() {
        return app;
    }

    private GitGuiFrame frame;
    private QuickGitFrame quickGitFrame;
    private Button toolbarButton;
    private MenuItem menuItem;
    private Warp warp;
    private BiConsumer<Menu, Path> contextMenuExtender;

    // Settings
    private GitGuiSubappSettings subappSettings;

    public GitGuiSubapp(App app) {
        this.app = app;
    }

    @Override
    public void initSubapp() {
        subappSettings = AppSettings2.load(new GitGuiSubappSettings());

        initWarp();
        createToolbarButton();
        createMenuItem();
        registerContextMenuExtender();
        log.debug("GitGuiSubapp initialized");
    }

    private void registerContextMenuExtender() {
        contextMenuExtender = (menu, path) -> {
            if (Files.isRegularFile(path)) {
                MenuItem item = new MenuItem(menu, SWT.PUSH);
                item.setText("QuickGit");
                item.addListener(SWT.Selection, e -> showQuickGit(path));
            }
        };
        FileBrowser2Frame fb = this.getApp().getFrameManager().getFrameByType(FileBrowser2Frame.class);
        if (fb != null) {
            fb.addContextMenuExtender(contextMenuExtender);
            log.debug("Registered Git History context menu extender");
        }
    }

    private void initWarp() {
        GitExecutorConfig config = GitExecutorConfig.builder()
            .gitExecutable("git")
            .pathSandbox(new SandboxRegistryAllAllowed())
            .build();
        warp = new Warp(config);
    }

    // =========================================================================
    // UI Registration
    // =========================================================================

    private void createToolbarButton() {
        Composite section = this.getApp().getToolbar().getSection(0);
        toolbarButton = new Button(section, SWT.PUSH | SWT.FLAT);
        toolbarButton.setText("G");
        toolbarButton.setToolTipText("Git GUI (Ctrl+Shift+G)");
        toolbarButton.addListener(SWT.Selection, e -> showOrCreate());
        this.getApp().getToolbar().layout(true);
        log.debug("Added GitGui button to toolbar");
    }

    private void createMenuItem() {
        Menu newMenu = this.getApp().getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Git GUI\tCtrl+Shift+G");
        menuItem.setAccelerator(SWT.CTRL | SWT.SHIFT | 'G');
        menuItem.addListener(SWT.Selection, e -> showOrCreate());
        log.debug("Added GitGui menu item");
    }

    // =========================================================================
    // Frame Management (Singleton)
    // =========================================================================

    /**
     * Show existing frame or create new one.
     */
    public GitGuiFrame showOrCreate() {
        if (frame != null && !frame.isDisposed()) {
            this.getApp().getFrameManager().showAndActivate(frame.getId());
            return frame;
        }
        return createFrame();
    }

    private GitGuiFrame createFrame() {
        FrameManager fm = this.getApp().getFrameManager();

        frame = new GitGuiFrame(this);
        fm.register(frame);
        frame.setPinned(true);

        fm.route(frame.getId(), frame.getDefaultPanel());

        log.info("Created GitGui frame: {}", frame.getId());
        return frame;
    }

    // =========================================================================
    // QuickGit Frame Management
    // =========================================================================

    /**
     * Show QuickGit frame for a specific file.
     * Creates frame if needed, then loads the file's history.
     */
    public void showQuickGit(Path file) {
        FrameManager fm = this.getApp().getFrameManager();

        if (quickGitFrame == null || quickGitFrame.isDisposed()) {
            quickGitFrame = new QuickGitFrame(this);
            fm.register(quickGitFrame);
            fm.route(quickGitFrame.getId(), quickGitFrame.getDefaultPanel());
            log.info("Created QuickGit frame: {}", quickGitFrame.getId());
        } else {
            fm.showAndActivate(quickGitFrame.getId());
        }

        quickGitFrame.setFile(file);
    }

    // =========================================================================
    // Git Operations
    // =========================================================================

    public Warp getWarp() {
        return warp;
    }

    // =========================================================================
    // Project Management
    // =========================================================================

    /**
     * Get the list of configured project paths.
     */
    public List<Path> getProjects() {
        String paths = subappSettings.getProjectPaths();
        if (paths == null || paths.isEmpty()) {
            return new ArrayList<>();
        }
        List<Path> result = new ArrayList<>();
        for (String p : paths.split("\\|")) {
            if (!p.isEmpty()) {
                result.add(Path.of(p));
            }
        }
        return result;
    }

    /**
     * Save the list of configured project paths.
     */
    public void saveProjects(List<Path> projects) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < projects.size(); i++) {
            if (i > 0) sb.append("|");
            sb.append(projects.get(i).toString());
        }
        subappSettings.setProjectPaths(sb.toString());
        AppSettings2.save(subappSettings);
        log.debug("Saved {} projects", projects.size());
    }

    /**
     * Add a project path.
     */
    public void addProject(Path path) {
        List<Path> projects = getProjects();
        if (!projects.contains(path)) {
            projects.add(path);
            saveProjects(projects);
        }
    }

    /**
     * Remove a project path.
     */
    public void removeProject(Path path) {
        List<Path> projects = getProjects();
        projects.remove(path);
        saveProjects(projects);
    }

    // =========================================================================
    // Subapp Interface
    // =========================================================================

    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        if ("quickgit".equals(frameId.getSuffix())) {
            // QuickGit frame - create but don't load any file yet
            quickGitFrame = new QuickGitFrame(this);
            return quickGitFrame;
        }
        // Main GitGui frame
        return createFrame();
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        if (frame != null && !frame.isDisposed() && frame.getId().equals(frameId)) {
            return frame;
        }
        if (quickGitFrame != null && !quickGitFrame.isDisposed() && quickGitFrame.getId().equals(frameId)) {
            return quickGitFrame;
        }
        return null;
    }

    @Override
    public void onFrameClosed(ContentFrame closedFrame) {
        if (closedFrame == frame) {
            frame = null;
            log.debug("GitGui frame closed");
        } else if (closedFrame == quickGitFrame) {
            quickGitFrame = null;
            log.debug("QuickGit frame closed");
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
        return "Git GUI";
    }

    // =========================================================================
    // Settings
    // =========================================================================

    public GitGuiSubappSettings getSubappSettings() {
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
        log.debug("Stopping GitGuiSubapp");

        // Remove context menu extender
        if (contextMenuExtender != null) {
            FileBrowser2Frame fb = this.getApp().getFrameManager().getFrameByType(FileBrowser2Frame.class);
            if (fb != null) {
                fb.removeContextMenuExtender(contextMenuExtender);
            }
            contextMenuExtender = null;
        }

        // Close GitGui frame
        if (frame != null && !frame.isDisposed()) {
            this.getApp().getFrameManager().removeFrame(frame);
        }
        frame = null;

        // Close QuickGit frame
        if (quickGitFrame != null && !quickGitFrame.isDisposed()) {
            this.getApp().getFrameManager().removeFrame(quickGitFrame);
        }
        quickGitFrame = null;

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

        log.info("GitGuiSubapp stopped");
    }
}
