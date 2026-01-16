package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;

public class LoggingCfg implements DS_SingleRowCfg {
    @DS_ORM DS_LoggingLevel loggingLevel = DS_LoggingLevel.INFO;

    public DS_LoggingLevel getLoggingLevel() {
        return loggingLevel;
    }

    public void setLoggingLevel(DS_LoggingLevel loggingLevel) {
        this.loggingLevel = loggingLevel;
    }
}
