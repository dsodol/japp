package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_MultiRowCollection;
import com.sodol.japp.core.cfg.DS_Rows;

import java.util.LinkedHashMap;
import java.util.Map;

public class LoggingClassLevelsCfg implements DS_MultiRowCollection {

    @DS_Rows(LoggingClassLevelsRowCfg.class)
    private Map<String, LoggingClassLevelsRowCfg> rows = new LinkedHashMap<>();

    public Map<String, LoggingClassLevelsRowCfg> getRows() {
        return rows;
    }

}
