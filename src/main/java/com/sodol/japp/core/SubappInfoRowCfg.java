package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_CfgCollectionRow;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;

public class SubappInfoRowCfg implements DS_CfgCollectionRow {

    @DS_ORM @DS_Key
    String className;

    @DS_ORM
    boolean enabled = false;

    @DS_ORM
    String description = "";

    @DS_ORM
    String iconName = "";

    public SubappInfoRowCfg() {
    }

    public SubappInfoRowCfg(String className) {
        this.className = className;
    }

    public String getClassName() {
        return className;
    }

    public void setClassName(String className) {
        this.className = className;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getIconName() {
        return iconName;
    }

    public void setIconName(String iconName) {
        this.iconName = iconName;
    }
}
