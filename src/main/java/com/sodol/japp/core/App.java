package com.sodol.japp.core;

// Commented out - no japp analog yet:
// import com.sodol.dscw.debug_api.DebugApiServer;
// import com.sodol.dscw.subapps.defaultsubapp.DefaultSubappSettings;
// import com.sodol.infra.DebugCursor;
// import com.sodol.infra.DebugCursorImage;
// import com.sodol.infra.DebugSettings;
// import com.sodol.infra.ErrorCollector;

import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.TrayItem;

import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.List;

public interface App extends Subapp {

    public static final String MAYAK_URL_DEFAULT = "http://192.168.1.17:8080";
    public static final String MAYAK_SECRET_DEFAULT = "mayak-secret-change-me";

    // Standard timestamp format for database storage (local time, no timezone)
    public static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    /**
     * Get this App instance.
     * Classes implementing App return this.
     * Classes composing an App return the composed App.
     */
    App getApp();

    Class<? extends Subapp> getDefaultSubappClasss();

    boolean isSubAppEnabledByDefault(Class clazz);

    // Commented out - no japp analog yet:
    // public DebugApiServer getDebugApiServer();

    public double getDpiScaleX();

    public double getDpiScaleY();

    // Commented out - no japp analog yet:
    // public DebugCursor getDebugCursor();
    // public DebugCursorImage getDebugCursorImage();
    // public ErrorCollector getErrorCollector();


    public Font getChatInputFont();

    public BaseAppMenu getMenu();

    public List<String> getAppClasses();

    public BaseAppToolbar getToolbar();

    public BaseAppStatusBar getStatusBar();

    public Font getAppFont();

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

    public Composite getStaging();

    FrameManager getFrameManager();

    // Commented out - no japp analog yet:
    // SubappManager getSubappManager();
    // DefaultSubappSettings getDefaultSubappSettings();

    public Font createFont();

    /**
     * Reinitialize fonts from current settings.
     * Called after settings change to create new font instances.
     */
    void initFontsFromSettings();

    public  Path getCloudStoragePath();

    public void notifyFileSelected(Path path);

    //public  Image loadScaledIcon(Display display, Path path, double scaleFactor);

    IconCache getIconCache();
}