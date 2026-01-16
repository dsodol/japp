package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_CfgCollectionRow;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * Row class for per-class view level thresholds.
 * Controls what log level is displayed in LogFrame for a specific class.
 */
public class LogFrameViewClassLevelRowCfg implements DS_CfgCollectionRow {

    @DS_ORM @DS_Key
    protected String className;

    @DS_ORM
    protected DS_LoggingLevel viewLevel = DS_LoggingLevel.DEFAULT;

    public LogFrameViewClassLevelRowCfg() {
    }

    public LogFrameViewClassLevelRowCfg(String className, DS_LoggingLevel viewLevel) {
        this.className = className;
        this.viewLevel = viewLevel;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public DS_LoggingLevel getViewLevel() {
        return viewLevel;
    }

    public void setViewLevel(DS_LoggingLevel viewLevel) {
        this.viewLevel = viewLevel;
    }
}
