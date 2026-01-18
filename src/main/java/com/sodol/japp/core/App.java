package com.sodol.japp.core;

// Commented out - no japp analog yet:
// import com.sodol.dscw.debug_api.DebugApiServer;
// import com.sodol.dscw.subapps.defaultsubapp.DefaultSubappSettings;
// import com.sodol.infra.DebugCursor;
// import com.sodol.infra.DebugCursorImage;
// import com.sodol.infra.DebugSettings;
import com.sodol.infra.ErrorCollector;

import com.sodol.japp.core.cfg.FilePathFavoritesCfg;
import com.sodol.japp.core.layouts.DSLayout;
import com.sodol.japp.subapps.default_subapp.DefaultSubapp;
import com.sodol.japp.subapps.texteditor.TextEditorFrame;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TrayItem;

import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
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

    // Commented out - no japp analog yet:
    // public DebugCursor getDebugCursor();
    // public DebugCursorImage getDebugCursorImage();

    public ErrorCollector getErrorCollector();

    public FontDataCfg getAppEditorFontDataCfg();

    public BaseAppMenu getMenu();

    public List<String> getAppClasses();

    public BaseAppToolbar getToolbar();

    public BaseAppStatusBar getStatusBar();

    public FontDataCfg getAppFontDataCfg();

    public Display getDisplay();

    public Shell getShell();

    public Path getWorkingDirectory();

    public boolean isNoDebugApiFlag();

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

}