package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.App;
import com.sodol.dscw.Subapp;
import com.sodol.dscw.layouts.LayoutName;
import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;
import org.eclipse.swt.graphics.Rectangle;

import java.nio.file.Files;
import java.nio.file.Path;

public class DefaultSubappSettings implements DS_SingleRowSettings {

    @DS_ORM protected LayoutName currentLayout;
    @DS_ORM protected String cloudStoragePath;
    @DS_ORM protected Integer windowX;
    @DS_ORM protected Integer windowY;
    @DS_ORM protected Integer windowWidth;
    @DS_ORM protected Integer windowHeight;
    @DS_ORM protected boolean windowMaximized;
    @DS_ORM protected boolean minimizeToTray;
    @DS_ORM protected boolean minimizeOnClose;
    @DS_ORM protected boolean startMinimized;
    @DS_ORM protected EnabledSubappsSettings enabledSubapps;
    @DS_ORM protected PinnedFramesSettings pinnedFrames;
    @DS_ORM protected FontSettings appFont;
    @DS_ORM protected FontSettings chatAreaFont;
    @DS_ORM protected SelectedTabsSettings selectedTabs;

    /**
     * Default constructor for ORM. Uses sensible defaults for window bounds.
     */
/*
    public DefaultSubappSettings() {
        this(0, 0, 800, 600);
    }
*/

    /**
     * Constructor with default window bounds.
     * Called by DefaultSubapp.init() with computed screen-relative bounds.
     */
/*
    public DefaultSubappSettings(int defaultX, int defaultY, int defaultWidth, int defaultHeight) {
        this.currentLayout = LayoutName.CENTER_LOG;
        this.cloudStoragePath = computeDefaultCloudStoragePath();
        this.windowX = defaultX;
        this.windowY = defaultY;
        this.windowWidth = defaultWidth;
        this.windowHeight = defaultHeight;
        this.windowMaximized = false;
        this.minimizeToTray = false;
        this.minimizeOnClose = false;
        this.startMinimized = false;
        this.enabledSubapps = new EnabledSubappsSettings();
        this.pinnedFrames = new PinnedFramesSettings();
        this.appFont = new FontSettings("Segoe UI", 9, 0);
        this.chatAreaFont = new FontSettings("Consolas", 10, 0);
    }
*/

    public DefaultSubappSettings(App app, int defaultX, int defaultY, int defaultWidth, int defaultHeight) {
        this.currentLayout = LayoutName.CENTER_LOG;
        this.cloudStoragePath = computeDefaultCloudStoragePath();
        this.windowX = defaultX;
        this.windowY = defaultY;
        this.windowWidth = defaultWidth;
        this.windowHeight = defaultHeight;
        this.windowMaximized = false;
        this.minimizeToTray = false;
        this.minimizeOnClose = false;
        this.startMinimized = false;
        this.enabledSubapps = new EnabledSubappsSettings(app);
        this.pinnedFrames = new PinnedFramesSettings(app);
        this.appFont = new FontSettings("Segoe UI", 9, 0);
        this.chatAreaFont = new FontSettings("Consolas", 10, 0);
        this.selectedTabs = new SelectedTabsSettings();
    }

    public LayoutName getCurrentLayout() { return currentLayout; }
    public void setCurrentLayout(LayoutName currentLayout) { this.currentLayout = currentLayout; }

    public String getCloudStoragePath() { return cloudStoragePath; }
    public void setCloudStoragePath(String cloudStoragePath) { this.cloudStoragePath = cloudStoragePath; }

    public Integer getWindowX() { return windowX; }
    public void setWindowX(Integer windowX) { this.windowX = windowX; }

    public Integer getWindowY() { return windowY; }
    public void setWindowY(Integer windowY) { this.windowY = windowY; }

    public Integer getWindowWidth() { return windowWidth; }
    public void setWindowWidth(Integer windowWidth) { this.windowWidth = windowWidth; }

    public Integer getWindowHeight() { return windowHeight; }
    public void setWindowHeight(Integer windowHeight) { this.windowHeight = windowHeight; }

    public boolean isWindowMaximized() { return windowMaximized; }
    public void setWindowMaximized(boolean windowMaximized) { this.windowMaximized = windowMaximized; }

    public boolean isMinimizeToTray() { return minimizeToTray; }
    public void setMinimizeToTray(boolean minimizeToTray) { this.minimizeToTray = minimizeToTray; }

    public boolean isMinimizeOnClose() { return minimizeOnClose; }
    public void setMinimizeOnClose(boolean minimizeOnClose) { this.minimizeOnClose = minimizeOnClose; }

    public boolean isStartMinimized() { return startMinimized; }
    public void setStartMinimized(boolean startMinimized) { this.startMinimized = startMinimized; }

    public boolean isEnabled(Class<? extends Subapp> clazz) {
        return enabledSubapps.isEnabled(clazz);
    }

    public void setEnabled(Class<? extends Subapp> clazz, boolean enabled) {
        enabledSubapps.setEnabled(clazz, enabled);
    }

    public PinnedFramesSettings getPinnedFrames() {
        return pinnedFrames;
    }

    public FontSettings getAppFont() {
        return appFont;
    }

    public FontSettings getChatAreaFont() {
        return chatAreaFont;
    }

    public SelectedTabsSettings getSelectedTabs() {
        return selectedTabs;
    }

    @Override
    public boolean shouldFlatten(String fieldName) {
        return switch (fieldName) {
            case "appFont", "chatAreaFont" -> true;
            default -> false;
        };
    }

    private static String computeDefaultCloudStoragePath() {
        String userHome = System.getProperty("user.home");
        Path oneDrivePath = Path.of(userHome, "OneDrive", ".dscw");
        if (Files.isDirectory(Path.of(userHome, "OneDrive"))) {
            return oneDrivePath.toString();
        }
        return Path.of(userHome, ".dscw").toString();
    }

    public Rectangle getWindowBounds() {
        return new Rectangle(windowX, windowY, windowWidth, windowHeight);
    }

    public EnabledSubappsSettings getEnabledSubapps() {
        return enabledSubapps;
    }
}
