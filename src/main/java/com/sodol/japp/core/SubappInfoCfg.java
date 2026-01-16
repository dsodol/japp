package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_MultiRowCollection;
import com.sodol.japp.core.cfg.DS_Rows;

import java.util.LinkedHashMap;
import java.util.Map;

public class SubappInfoCfg implements DS_MultiRowCollection {

    @DS_Rows(SubappInfoRowCfg.class)
    private Map<String, SubappInfoRowCfg> rows = new LinkedHashMap<>();

    public Map<String, SubappInfoRowCfg> getRows() {
        return rows;
    }

    @Override
    public void loadCfg() {
        DS_MultiRowCollection.super.loadCfg();
    }
}
