package com.sodol.dscw.settings2.pojo;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SettingsCollectionRow;

/**
 * Row class for per-class view level filtering.
 *
 * Controls what log levels appear in LogFrame display for each class,
 * separate from actual logger levels.
 *
 * @see ClassViewLevelsSettings Collection class that holds rows
 */
public class ClassViewLevelRow implements DS_SettingsCollectionRow {

    @DS_ORM protected String className;
    @DS_ORM protected String level;
    @DS_ORM protected boolean locked;

    public ClassViewLevelRow() {}

    public ClassViewLevelRow(String className, String level, boolean locked) {
        this.className = className;
        this.level = level;
        this.locked = locked;
    }

    public String getClassName() { return className; }
    public void setClassName(String className) { this.className = className; }

    public String getLevel() { return level; }
    public void setLevel(String level) { this.level = level; }

    public boolean isLocked() { return locked; }
    public void setLocked(boolean locked) { this.locked = locked; }
}
