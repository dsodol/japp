package com.sodol.japp.subapps.sputnik_ide;

import com.sodol.japp.core.App;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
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

    public Sputnik_IDE_Subapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        loadCfg();

        logWatcherFrame = new LogWatcherFrame(this);
        logWatcherFrame.createContent();

        log.debug("Sputnik_IDE_Subapp initialized");
    }

    @Override
    public void stopSubapp() {
        saveCfg();

        if (logWatcherFrame != null && !logWatcherFrame.isDisposed()) {
            logWatcherFrame.stopWatchers();
            app.removeFrame(logWatcherFrame);
            logWatcherFrame = null;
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
