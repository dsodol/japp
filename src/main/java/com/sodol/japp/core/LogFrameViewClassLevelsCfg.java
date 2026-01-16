package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_MultiRowCollection;
import com.sodol.japp.core.cfg.DS_Rows;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Collection of per-class view level thresholds for LogFrame.
 * Controls what log levels are DISPLAYED (separate from what's logged).
 */
public class LogFrameViewClassLevelsCfg implements DS_MultiRowCollection {

    @DS_Rows(LogFrameViewClassLevelRowCfg.class)
    private Map<String, LogFrameViewClassLevelRowCfg> rows = new LinkedHashMap<>();

    public Map<String, LogFrameViewClassLevelRowCfg> getRows() {
        return rows;
    }
}
