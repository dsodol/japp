package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_CfgCollectionRow;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_Rows;

public class LoggingClassLevelsRowCfg implements DS_CfgCollectionRow {

    @DS_ORM @DS_Key
    String classOrPackageName;

    @DS_ORM DS_LoggingLevel loggingLevel;

}
