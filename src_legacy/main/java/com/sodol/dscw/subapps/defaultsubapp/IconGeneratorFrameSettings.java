package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

import java.awt.Font;

/**
 * Settings for IconGeneratorFrame.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code bgColor}, {@code fgColor} — last used colors</li>
 *   <li>{@code fontFamily}, {@code fontStyle} — last used font settings</li>
 *   <li>{@code lastSaveDirectory} — last save directory</li>
 * </ul>
 */
public class IconGeneratorFrameSettings implements DS_SingleRowSettings {

    @DS_ORM protected String bgColor = "#4A90D9";
    @DS_ORM protected String fgColor = "#FFFFFF";
    @DS_ORM protected String fontFamily = "Arial";
    @DS_ORM protected int fontStyle = Font.BOLD;
    @DS_ORM protected int fontSizePercent = 67;  // Percentage of icon size (default 67%)
    @DS_ORM protected String lastSaveDirectory = "";

    public String getBgColor() { return bgColor; }
    public void setBgColor(String bgColor) { this.bgColor = bgColor; }

    public String getFgColor() { return fgColor; }
    public void setFgColor(String fgColor) { this.fgColor = fgColor; }

    public String getFontFamily() { return fontFamily; }
    public void setFontFamily(String fontFamily) { this.fontFamily = fontFamily; }

    public int getFontStyle() { return fontStyle; }
    public void setFontStyle(int fontStyle) { this.fontStyle = fontStyle; }

    public int getFontSizePercent() { return fontSizePercent; }
    public void setFontSizePercent(int fontSizePercent) { this.fontSizePercent = fontSizePercent; }

    public String getLastSaveDirectory() { return lastSaveDirectory; }
    public void setLastSaveDirectory(String lastSaveDirectory) { this.lastSaveDirectory = lastSaveDirectory; }
}
