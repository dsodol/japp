package com.sodol.japp.core;

import com.sodol.infra.windows.User32;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

public class TestIconApp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    Shell shell;
    Display display;
    Path workingDirectory;

    protected void run(String[] args) {

        this.workingDirectory = Path.of("c:\\users\\dsodo\\project\\2026\\japp");

        System.setProperty("swt.library.path", workingDirectory+"/data/swt_dlls");

        ///////////////////////// icon

        // Set AppUserModelID before Display creation (required by SWT)
        //Display.setAppName(getAppUserModelID());

        this.display = new Display();
        Global_UI_Utils.setDISPLAY(display);

        this.shell = new Shell(display);

        ProjectApps projectApps = new ProjectApps(workingDirectory);

/*
        IconCache iconCache = new IconCache(this.display, workingDirectory);

        String iconPath = projectApps.getIconPathForClass(this.getClass().getName());
        Image[] appIcons = null;
        if (iconPath != null) {
            appIcons = iconCache.loadIcons(display, workingDirectory.resolve(iconPath));
        }
        if (appIcons == null || appIcons.length == 0) {
            // Fallback to default
            appIcons = iconCache.get(IconCache.APP);
        }

*/


        shell.open();


        try {

            // Set Per Monitor v2 DPI awareness before Display creation
            User32.SetProcessDpiAwarenessContext(User32.DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);

            // Event loop
            while (!shell.isDisposed()) {
                try {
                    if (!display.readAndDispatch()) {
                        display.sleep();
                    }
                } catch (IllegalArgumentException | SWTException e) {
                    e.printStackTrace();
                    log.error("Error in event loop: "+e.getMessage(), e);
                }
            }

            display.dispose();

            // Thread leak detection: check for lingering app threads
            //checkForLingeringThreads();

        } catch (Throwable t) {
            // Log if logging is available
            try {
                log.error("App failed: {}", t.getMessage(), t);
            } catch (Throwable ignored) {
                // Logging not initialized yet
            }

            // Show error: dialog for GUI, stderr for console
            if (System.console() != null) {
                System.err.println("ERROR: " + t.getMessage());
                t.printStackTrace();
            } else {
                showStartupErrorDialog(t, args);
            }
            System.exit(1);
        }

    }

    private void showStartupErrorDialog(Throwable t, String[] args) {
    }

    public static void main(String[] args) {
        new TestIconApp().run(args);
    }

}
