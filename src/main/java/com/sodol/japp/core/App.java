package com.sodol.japp.core;

import com.sodol.japp.debug_api.DebugApiServer;
import com.sodol.japp.debug_api.DebugCursor;
import com.sodol.japp.debug_api.DebugCursorImage;
import com.sodol.infra.ErrorCollector;

import com.sodol.japp.core.cfg.FilePathFavoritesCfg;
import com.sodol.japp.core.layouts.DSLayout;
import com.sodol.japp.subapps.default_subapp.DefaultSubapp;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TrayItem;

import java.nio.file.Path;
import java.util.List;

public interface App {


/*
    Class<? extends Subapp> getDefaultSubappClasss();

    boolean isSubAppEnabledByDefault(Class clazz);

    // Commented out - no japp analog yet:
    // public DebugApiServer getDebugApiServer();
*/

    public double getDpiScaleX();

    public double getDpiScaleY();

    public DebugCursor getDebugCursor();

    public DebugCursorImage getDebugCursorImage();

    public ErrorCollector getErrorCollector();

    public FontDataCfg getDefaultEditorFontDataCfg();

    public FontDataCfg getDefaultMonospacedFontDataCfg();

    public BaseAppMenu getMenu();

    public List<String> getAppClasses();

    public BaseAppToolbar getToolbar();

    public BaseAppStatusBar getStatusBar();

    public FontDataCfg getAppFontDataCfg();

    public Display getDisplay();

    public Shell getShell();

    public Path getWorkingDirectory();

    public Path getConfigDirectory();

    public boolean isNoDebugApiFlag();

    public DebugApiServer getDebugApiServer();

    // Commented out - no japp analog yet:
    // public DebugSettings getDebugSettings();

    public String getBuildNumber();

    public TrayItem getTrayItem();

    public Image getAppIcon();

    public String getAppName();

    public Font createFont(Display display, String name, int size, int style);

    public DSPanel getStaging();

    public Font createFont();

    public String getCloudStoragePath();

    public String getPerMachineStoragePathDir();

    public FilePathFavoritesCfg getFilePathFavorites();

    //public void notifyFileSelected(Path path);

    //public  Image loadScaledIcon(Display display, Path path, double scaleFactor);

    IconCache getIconCache();

    void removeFrame(ContentFrame frame);

    void showAndActivateFrame(ContentFrame frame);

    DSLayout getLayout();

    void route(ContentFrame frame, PanelName targetPanel);

    void hide(ContentFrame frame);

    void activate(ContentFrame frame);

    List<ContentFrame> getAllFrames();

    PanelName getLocation(ContentFrame frame);

    DefaultSubapp getdefaultSubapp();

    /** Return the single subapp instance of the given type, or null if none is registered. */
    <T extends Subapp> T getSubapp(Class<T> type);

    /**
     * Return the first loaded subapp assignable to the given type (e.g. a service interface a
     * subapp implements), or null. Unlike {@link #getSubapp}, {@code type} need not extend Subapp.
     */
    <T> T findSubapp(Class<T> type);

    /** Return all loaded subapps implementing a service. */
    <T> List<T> findSubapps(Class<T> type);

    void setSaveHandler(Runnable handler);

    void openLoggingOptions(String initialFilter);

    /**
     * Exit the application for real: bypasses minimize-on-close, then runs the normal close
     * sequence (subapps are asked, layout is saved). Must be called on the display thread.
     */
    void requestExit();

}
