package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_CfgCollectionRow;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_Rows;

public class LoggingClassLevelsRowCfg implements DS_CfgCollectionRow {

    @DS_ORM @DS_Key
    String classOrPackageName;

    @DS_ORM DS_LoggingLevel loggingLevel;

    public LoggingClassLevelsRowCfg() {
    }

    public LoggingClassLevelsRowCfg(String classOrPackageName, DS_LoggingLevel loggingLevel) {
        this.classOrPackageName = classOrPackageName;
        this.loggingLevel = loggingLevel;
    }

    public String getClassOrPackageName() {
        return classOrPackageName;
    }

    public void setClassOrPackageName(String classOrPackageName) {
        this.classOrPackageName = classOrPackageName;
    }

    public DS_LoggingLevel getLoggingLevel() {
        return loggingLevel;
    }

    public void setLoggingLevel(DS_LoggingLevel loggingLevel) {
        this.loggingLevel = loggingLevel;
    }
}
