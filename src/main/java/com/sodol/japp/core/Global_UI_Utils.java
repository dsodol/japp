package com.sodol.japp.core;

import com.sodol.japp.ui.LogicalFontData;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.*;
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

    /**
     * Find which monitor contains the center of the given bounds.
     * @return Monitor containing the bounds center, or null if none
     */
    public static Monitor findMonitorForBounds(Display display, Rectangle bounds) {
        if (bounds == null) return null;
        int centerX = bounds.x + bounds.width / 2;
        int centerY = bounds.y + bounds.height / 2;
        for (Monitor monitor : display.getMonitors()) {
            if (monitor.getBounds().contains(centerX, centerY)) {
                return monitor;
            }
        }
        return null;
    }

    /**
     * Get monitor by index, falling back to primary if index is invalid.
     */
    public static Monitor getMonitorByIndex(Display display, int index) {
        Monitor[] monitors = display.getMonitors();
        if (index >= 0 && index < monitors.length) {
            return monitors[index];
        }
        return display.getPrimaryMonitor();
    }

    /**
     * Get the index of a monitor in the display's monitor array.
     * @return Monitor index, or 0 (primary) if not found
     */
    public static int getMonitorIndex(Display display, Monitor monitor) {
        Monitor[] monitors = display.getMonitors();
        for (int i = 0; i < monitors.length; i++) {
            if (monitors[i].equals(monitor)) {
                return i;
            }
        }
        return 0;
    }

    /**
     * Validate and adjust window bounds for restoration.
     * Ensures window fits within the target monitor's client area.
     * @param bounds Window bounds to validate
     * @param fallbackMonitorIndex Monitor index to use if bounds center is not on any monitor
     * @return Valid bounds constrained to fit on screen
     */
    public static Rectangle validateWindowBounds(Display display, Rectangle bounds, int fallbackMonitorIndex) {
        Monitor boundsMonitor = findMonitorForBounds(display, bounds);

        // Use found monitor or fallback
        Monitor targetMonitor = (boundsMonitor != null)
            ? boundsMonitor
            : getMonitorByIndex(display, fallbackMonitorIndex);
        Rectangle monitorArea = targetMonitor.getClientArea();

        Rectangle result = new Rectangle(bounds.x, bounds.y, bounds.width, bounds.height);

        // Constrain size to fit monitor
        result.width = Math.min(result.width, monitorArea.width);
        result.height = Math.min(result.height, monitorArea.height);

        // Adjust position if window extends beyond monitor edges
        if (result.x < monitorArea.x) {
            result.x = monitorArea.x;
        }
        if (result.y < monitorArea.y) {
            result.y = monitorArea.y;
        }
        if (result.x + result.width > monitorArea.x + monitorArea.width) {
            result.x = monitorArea.x + monitorArea.width - result.width;
        }
        if (result.y + result.height > monitorArea.y + monitorArea.height) {
            result.y = monitorArea.y + monitorArea.height - result.height;
        }

        return result;
    }

    public static FontData fontDataFromLogicalFontData(LogicalFontData logicalFontData) {
        FontData fontData = new FontData(logicalFontData.getName(), logicalFontData.getSize(), 0);
        if (logicalFontData.isBold()) {
            fontData.setStyle(fontData.getStyle() | SWT.BOLD);
        }
        if (logicalFontData.isItalic()) {
            fontData.setStyle(fontData.getStyle() | SWT.ITALIC);
        }
        return fontData;
    }

    public static LogicalFontData logicalFontDataFromFontData(FontData fd) {
        LogicalFontData logicalFontData = new LogicalFontData(fd.getName(), fd.getHeight());
        if ((fd.getStyle() & SWT.BOLD) != 0) {
            logicalFontData.setBold(true);
        }
        if ((fd.getStyle() & SWT.ITALIC) != 0) {
            logicalFontData.setItalic(true);
        }
        return logicalFontData;
    }

    protected static int calculateFontHeight(Font font) {

        GC gc = new GC(getDISPLAY());  // or new GC(display)                                                                                            gc.setFont(font);
        FontMetrics fm = gc.getFontMetrics();                                                                                                      int height = fm.getHeight();  // total line height
        gc.dispose();

        return fm.getHeight();
    }

}
