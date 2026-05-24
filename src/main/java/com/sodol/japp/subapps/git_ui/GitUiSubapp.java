package com.sodol.japp.subapps.git_ui;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.git_warp_drive.Warp;
import com.sodol.git_warp_drive.executor.GitExecutorConfig;
import com.sodol.infra.SandboxRegistryAllAllowed;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_Label;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.ToolbarButton;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.Duration;
import java.util.ArrayList;

/**
 * Git UI subapp.
 *
 * <p>Multi-instance: each frame is an independent git workspace view. A frame is
 * NOT bound to a particular repository — the user selects any repository inside
 * the frame and can switch at any time. Multiple frames may view the same repo.
 * Because of that, there is no path-keyed deduplication here (unlike TextEditor):
 * the base {@link Subapp#frames} set is the only tracking needed.
 *
 * <p>Holds one shared {@link Warp} for all frames. Warp's executor keeps a
 * per-repository lock, so sharing one instance serializes operations on the same
 * repository automatically while letting different repositories run concurrently.
 */
public class GitUiSubapp extends Subapp implements DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Minimum poll interval, to keep a stray small value from busy-looking. */
    private static final int MIN_AUTO_REFRESH_SECONDS = 1;

    private ToolbarButton toolbarButton;
    private MenuItem menuItem;

    /** How often each visible Git view re-runs git status. Editable in Options. */
    @DS_ORM
    @DS_Label("Auto-refresh interval (seconds)")
    protected int autoRefreshSeconds = 1;

    /**
     * Shared git executor. The user picks repositories through a directory dialog,
     * so the GUI is the access control — an all-allowed sandbox is correct here
     * (see SandboxRegistryAllAllowed).
     */
    private final Warp warp;

    public GitUiSubapp(App app) {
        super(app);
        GitExecutorConfig config = GitExecutorConfig.builder()
                .pathSandbox(new SandboxRegistryAllAllowed())
                .defaultTimeout(Duration.ofMinutes(2))
                .build();
        this.warp = new Warp(config);
    }

    /**
     * The shared git executor frames use to run commands.
     */
    public Warp getWarp() {
        return warp;
    }

    /**
     * Poll interval in milliseconds for visible Git views, clamped to a minimum.
     */
    public int getAutoRefreshMillis() {
        int seconds = Math.max(MIN_AUTO_REFRESH_SECONDS, autoRefreshSeconds);
        return seconds * 1000;
    }

    @Override
    public void initSubapp() {
        loadCfg();
        createToolbarButton();
        createMenuItem();
        log.debug("GitUiSubapp initialized (autoRefreshSeconds={})", autoRefreshSeconds);
    }

    // =========================================================================
    // UI Registration
    // =========================================================================

    private void createToolbarButton() {
        toolbarButton = getApp().getToolbar().getSubappsSection().addButton(
                "Git",
                "New Git view",
                this::createNew
        );
        log.debug("Added Git UI button to toolbar");
    }

    private void createMenuItem() {
        Menu newMenu = getApp().getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Git View");
        menuItem.addListener(SWT.Selection, e -> createNew());
        log.debug("Added Git UI menu item");
    }

    // =========================================================================
    // Frame Creation
    // =========================================================================

    /**
     * Create a new git view frame with no repository selected.
     */
    public GitUiFrame createNew() {
        GitUiFrame frame = new GitUiFrame(this);
        frame.createContent();
        getApp().route(frame, frame.getDefaultPanel());
        log.info("Created Git UI frame");
        return frame;
    }

    // =========================================================================
    // Subapp Interface
    // =========================================================================

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        if (!frameClassName.endsWith("GitUiFrame")) {
            return null;
        }

        // Restore a pinned frame. The persisted repoPath (if any) is applied by
        // loadPersistenceSuffix; the frame renders it in createContent.
        GitUiFrame frame = new GitUiFrame(this);
        frame.createContent();
        if (suffix != null) {
            frame.loadPersistenceSuffix(suffix);
        }
        return frame;
    }

    @Override
    public boolean canCreateNew() {
        return true;
    }

    @Override
    public String getMenuLabel() {
        return "Git View";
    }

    @Override
    public void saveSubapp() {
        saveCfg();
    }

    @Override
    public void stopSubapp() {
        log.debug("Stopping GitUiSubapp");
        saveCfg();

        for (ContentFrame frame : new ArrayList<>(frames)) {
            getApp().removeFrame(frame);
        }
        frames.clear();

        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            getApp().getToolbar().layout(true);
        }

        if (menuItem != null && !menuItem.isDisposed()) {
            menuItem.dispose();
            menuItem = null;
        }

        log.info("GitUiSubapp disposed");
    }
}
