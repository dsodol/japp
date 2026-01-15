package com.sodol.japp.core;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class Global_UI_Utils {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static Display DISPLAY;

    public static Font createFont(String name, int size, int style) {
        FontData fd = new FontData(name, size, style);
        fd.data.lfQuality = 5;  // CLEARTYPE_QUALITY
        return new Font(DISPLAY, fd);
    }

    public static Font createFont(FontData fontData) {
        FontData fd = new FontData(fontData);
        fd.data.lfQuality = 5;  // CLEARTYPE_QUALITY
        return new Font(DISPLAY, fd);
    }

    public static Display getDISPLAY() {
        return DISPLAY;
    }

    public static void setDISPLAY(Display DISPLAY) {
        Global_UI_Utils.DISPLAY = DISPLAY;
    }

    /**
     * Setup system tray.
     * @return TrayItem or null if tray not available
     */
    public static TrayItem createSystemTray(Display display, Shell shell, Image icon,
                                            String appName, Runnable onRestore, Runnable onExit) {
        log.debug("createSystemTray() called, icon={}, appName={}", icon, appName);

        Tray tray = display.getSystemTray();
        log.debug("systemTray={}", tray);
        if (tray == null) {
            log.warn("System tray not available");
            return null;
        }

        TrayItem trayItem = new TrayItem(tray, SWT.NONE);
        log.debug("created TrayItem={}", trayItem);
        trayItem.setToolTipText(appName);

        if (icon != null) {
            trayItem.setImage(icon);
            log.debug("tray icon image set");
        } else {
            log.warn("icon is NULL - tray item will be invisible!");
        }

        // Left click - restore
        trayItem.addListener(SWT.Selection, e -> onRestore.run());

        // Right click menu
        Menu trayMenu = new Menu(shell, SWT.POP_UP);

        MenuItem showItem = new MenuItem(trayMenu, SWT.PUSH);
        showItem.setText("Show");
        showItem.addListener(SWT.Selection, e -> onRestore.run());

        new MenuItem(trayMenu, SWT.SEPARATOR);

        MenuItem exitItem = new MenuItem(trayMenu, SWT.PUSH);
        exitItem.setText("Exit");
        exitItem.addListener(SWT.Selection, e -> onExit.run());

        trayItem.addListener(SWT.MenuDetect, e -> trayMenu.setVisible(true));

        log.debug("createSystemTray() returning trayItem={}", trayItem);
        return trayItem;
    }

}
