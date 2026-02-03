package com.sodol.japp.subapps.sputnik_ide;

import com.sodol.japp.core.App;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.ToolbarButton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Sputnik IDE Subapp - Development tools for japp.
 *
 * Currently provides:
 * - LogWatcherFrame: Monitor log files under logs/ directory
 */
public class Sputnik_IDE_Subapp extends Subapp implements DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private LogWatcherFrame logWatcherFrame;
    private ToolbarButton toolbarButton;

    public Sputnik_IDE_Subapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        loadCfg();

        logWatcherFrame = new LogWatcherFrame(this);
        logWatcherFrame.createContent();

        createToolbarButton();

        log.debug("Sputnik_IDE_Subapp initialized");
    }

    private void createToolbarButton() {
        toolbarButton = app.getToolbar().getSubappsSection().addButton(
                "LW",
                "Log Watcher",
                this::showLogWatcher
        );
        log.debug("Added Log Watcher button to toolbar");
    }

    /**
     * Show and activate the log watcher frame.
     */
    public void showLogWatcher() {
        if (logWatcherFrame != null) {
            app.showAndActivateFrame(logWatcherFrame);
        }
    }

    @Override
    public void stopSubapp() {
        saveCfg();

        if (logWatcherFrame != null && !logWatcherFrame.isDisposed()) {
            logWatcherFrame.stopWatchers();
            app.removeFrame(logWatcherFrame);
            logWatcherFrame = null;
        }

        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            app.getToolbar().requestLayout();
        }

        log.debug("Sputnik_IDE_Subapp stopped");
    }

    @Override
    public boolean canCreateNew() {
        return true;
    }

    @Override
    public String getMenuLabel() {
        return "Log Watcher";
    }

    public LogWatcherFrame getLogWatcherFrame() {
        return logWatcherFrame;
    }
}
