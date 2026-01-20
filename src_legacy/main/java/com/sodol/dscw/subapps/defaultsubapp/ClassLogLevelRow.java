package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SettingsCollectionRow;

/**
 * Row class for per-class log level overrides.
 *
 * Table columns:
 * - className TEXT (primary key)
 * - level TEXT (LogLevel enum)
 * - locked INTEGER (boolean)
 *
 * @see ClassLogLevelsSettings Collection class that holds rows
 */
public class ClassLogLevelRow implements DS_SettingsCollectionRow {

    @DS_ORM protected String className;
    @DS_ORM protected LogLevel level;
    @DS_ORM protected boolean locked;

    // Getters/setters
    public String getClassName() { return className; }
    public void setClassName(String className) { this.className = className; }

    public LogLevel getLevel() { return level; }
    public void setLevel(LogLevel level) { this.level = level; }

    public boolean isLocked() { return locked; }
    public void setLocked(boolean locked) { this.locked = locked; }
}
