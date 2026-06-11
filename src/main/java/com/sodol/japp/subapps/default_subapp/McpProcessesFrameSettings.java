package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;

/**
 * Settings for McpProcessesFrame.
 */
public class McpProcessesFrameSettings implements DS_SingleRowCfg {

    @DS_ORM protected boolean showCompleted = false;

    public boolean isShowCompleted() {
        return showCompleted;
    }

    public void setShowCompleted(boolean showCompleted) {
        this.showCompleted = showCompleted;
    }
}
