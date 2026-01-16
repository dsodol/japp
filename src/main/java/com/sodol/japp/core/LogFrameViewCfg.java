package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;

/**
 * Settings for LogFrame display preferences.
 * Persisted via AppCfgJson.
 */
public class LogFrameViewCfg implements DS_SingleRowCfg {

    // Display field visibility
    @DS_ORM protected boolean showTimestamp = true;
    @DS_ORM protected boolean showLevel = true;
    @DS_ORM protected boolean showClass = true;
    @DS_ORM protected boolean showMethod = true;
    @DS_ORM protected boolean showLine = true;
    @DS_ORM protected boolean useFullClass = false;

    // Filter settings (toolbar state)
    @DS_ORM protected String levelFilter = "TRACE";
    @DS_ORM protected String classFilter = "";

    // Buffer settings
    @DS_ORM protected int maxRecords = 10000;

    // UI state
    @DS_ORM protected boolean autoScroll = true;

    // Log font settings
    @DS_ORM protected String fontFamily = "Consolas";
    @DS_ORM protected int fontSize = 10;
    @DS_ORM protected int fontStyle = 0;

    // Getters and setters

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
}
