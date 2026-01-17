package com.sodol.japp.core;

/**
 * Row class for per-class view level thresholds.
 * Controls what log level is displayed in LogFrame for a specific class.
 *
 * Extends LoggingClassLevelsRowCfg to inherit structure, but exists as a
 * separate type for distinct JSON persistence (stored in a different file).
 */
public class LogFrameViewClassLevelRowCfg extends LoggingClassLevelsRowCfg {

    public LogFrameViewClassLevelRowCfg() {
    }

    public LogFrameViewClassLevelRowCfg(String classOrPackageName, DS_LoggingLevel loggingLevel) {
        super(classOrPackageName, loggingLevel);
    }
}
