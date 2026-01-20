package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;
import com.sodol.dscw.settings2.pojo.ClassViewLevelsSettings;

/**
 * Settings for LogFrame.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>View display: showTimestamp, showLevel, showClass, showMethod, showLine, useFullClass</li>
 *   <li>Filter: levelFilter, classFilter</li>
 *   <li>Buffer: maxRecords</li>
 *   <li>UI state: autoScroll</li>
 *   <li>Dialog size: dialogWidth, dialogHeight (nullable)</li>
 *   <li>Font: fontFamily, fontSize, fontStyle</li>
 * </ul>
 *
 * <p>Per-class view levels are stored separately via {@link ClassViewLevelsSettings}.
 */
public class LogFrameSettings implements DS_SingleRowSettings {

    // View display settings
    @DS_ORM protected boolean showTimestamp = true;
    @DS_ORM protected boolean showLevel = true;
    @DS_ORM protected boolean showClass = true;
    @DS_ORM protected boolean showMethod = true;
    @DS_ORM protected boolean showLine = true;
    @DS_ORM protected boolean useFullClass = true;

    // Filter settings
    @DS_ORM protected String levelFilter = "TRACE";
    @DS_ORM protected String classFilter = "";

    // Buffer settings
    @DS_ORM protected int maxRecords = 10000;

    // UI state
    @DS_ORM protected boolean autoScroll = true;

    // Dialog size (nullable - use defaults if not set)
    @DS_ORM protected Integer dialogWidth;
    @DS_ORM protected Integer dialogHeight;

    // Log font settings
    @DS_ORM protected String fontFamily = "Consolas";
    @DS_ORM protected int fontSize = 10;
    @DS_ORM protected int fontStyle = 0;

    // Per-class view levels (separate table) - not persisted with this class
    private ClassViewLevelsSettings classViewLevels;

    /**
     * Load per-class view levels from separate table.
     * Called after AppSettings2.load().
     */
    public void loadClassViewLevels() {
        classViewLevels = new ClassViewLevelsSettings();
        AppSettings2.load(classViewLevels);
    }

    /**
     * Save per-class view levels to separate table.
     * Called after AppSettings2.save().
     */
    public void saveClassViewLevels() {
        AppSettings2.save(classViewLevels);
    }

    // =========================================================================
    // Getters and Setters
    // =========================================================================

    public boolean isShowTimestamp() {
        return showTimestamp;
    }

    public void setShowTimestamp(boolean showTimestamp) {
        this.showTimestamp = showTimestamp;
    }

    public boolean isShowLevel() {
        return showLevel;
    }

    public void setShowLevel(boolean showLevel) {
        this.showLevel = showLevel;
    }

    public boolean isShowClass() {
        return showClass;
    }

    public void setShowClass(boolean showClass) {
        this.showClass = showClass;
    }

    public boolean isShowMethod() {
        return showMethod;
    }

    public void setShowMethod(boolean showMethod) {
        this.showMethod = showMethod;
    }

    public boolean isShowLine() {
        return showLine;
    }

    public void setShowLine(boolean showLine) {
        this.showLine = showLine;
    }

    public boolean isUseFullClass() {
        return useFullClass;
    }

    public void setUseFullClass(boolean useFullClass) {
        this.useFullClass = useFullClass;
    }

    public String getLevelFilter() {
        return levelFilter;
    }

    public void setLevelFilter(String levelFilter) {
        this.levelFilter = levelFilter;
    }

    public String getClassFilter() {
        return classFilter;
    }

    public void setClassFilter(String classFilter) {
        this.classFilter = classFilter;
    }

    public int getMaxRecords() {
        return maxRecords;
    }

    public void setMaxRecords(int maxRecords) {
        this.maxRecords = maxRecords;
    }

    public boolean isAutoScroll() {
        return autoScroll;
    }

    public void setAutoScroll(boolean autoScroll) {
        this.autoScroll = autoScroll;
    }

    public Integer getDialogWidth() {
        return dialogWidth;
    }

    public void setDialogWidth(Integer dialogWidth) {
        this.dialogWidth = dialogWidth;
    }

    public Integer getDialogHeight() {
        return dialogHeight;
    }

    public void setDialogHeight(Integer dialogHeight) {
        this.dialogHeight = dialogHeight;
    }

    public String getFontFamily() {
        return fontFamily;
    }

    public void setFontFamily(String fontFamily) {
        this.fontFamily = fontFamily;
    }

    public int getFontSize() {
        return fontSize;
    }

    public void setFontSize(int fontSize) {
        this.fontSize = fontSize;
    }

    public int getFontStyle() {
        return fontStyle;
    }

    public void setFontStyle(int fontStyle) {
        this.fontStyle = fontStyle;
    }

    public ClassViewLevelsSettings getClassViewLevels() {
        return classViewLevels;
    }
}
