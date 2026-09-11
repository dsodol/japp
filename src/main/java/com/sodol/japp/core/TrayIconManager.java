package com.sodol.japp.core;

import com.sodol.infra.windows.TrayNotify;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Manages system tray icon with badge overlay and force-visible support.
 *
 * Features:
 * - Badge overlays (colored dots) composited onto the base icon
 * - Force-visible via ITrayNotify::SetPreference (Windows 7+)
 * - Context menu with Show/Exit options
 * - Click to restore
 */
public class TrayIconManager {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public enum BadgeType {
        NONE,
        DOT_RED,
        DOT_GREEN,
        DOT_YELLOW,
        DOT_BLUE
    }

    private final Display display;
    private final Shell shell;
    private final Image baseIcon;
    private final String appName;
    private final Runnable onRestore;
    private final Runnable onExit;

    private TrayItem trayItem;
    private Menu trayMenu;
    private Image currentIcon;  // Currently displayed icon (may be composited)
    private BadgeType currentBadge = BadgeType.NONE;
    private boolean forceVisible = false;

    // Badge size as fraction of icon size
    private static final double BADGE_SIZE_RATIO = 0.35;

    /**
     * Create a TrayIconManager.
     *
     * @param display   SWT Display
     * @param shell     Application shell
     * @param baseIcon  Base icon image
     * @param appName   Application name (shown in tooltip)
     * @param onRestore Callback when user clicks to restore
     * @param onExit    Callback when user clicks Exit
     */
    public TrayIconManager(Display display, Shell shell, Image baseIcon,
                           String appName, Runnable onRestore, Runnable onExit) {
        this.display = display;
        this.shell = shell;
        this.baseIcon = baseIcon;
        this.appName = appName;
        this.onRestore = onRestore;
        this.onExit = onExit;
    }

    /**
     * Show the tray icon.
     *
     * @return true if tray icon was created successfully
     */
    public boolean show() {
        if (trayItem != null) {
            log.debug("Tray icon already shown");
            return true;
        }

        Tray tray = display.getSystemTray();
        if (tray == null) {
            log.warn("System tray not available");
            return false;
        }

        trayItem = new TrayItem(tray, SWT.NONE);
        trayItem.setToolTipText(appName);

        // Set initial icon
        updateIcon();

        // Left click - restore
        trayItem.addListener(SWT.Selection, e -> {
            if (onRestore != null) {
                onRestore.run();
            }
        });

        // Right click menu
        trayMenu = new Menu(shell, SWT.POP_UP);

        MenuItem showItem = new MenuItem(trayMenu, SWT.PUSH);
        showItem.setText("Show");
        showItem.addListener(SWT.Selection, e -> {
            if (onRestore != null) {
                onRestore.run();
            }
        });

        new MenuItem(trayMenu, SWT.SEPARATOR);

        MenuItem exitItem = new MenuItem(trayMenu, SWT.PUSH);
        exitItem.setText("Exit");
        exitItem.addListener(SWT.Selection, e -> {
            if (onExit != null) {
                onExit.run();
            }
        });

        trayItem.addListener(SWT.MenuDetect, e -> trayMenu.setVisible(true));

        log.debug("Tray icon created: trayItem={}", trayItem);

        // Apply force-visible if requested
        if (forceVisible) {
            applyForceVisible(true);
        }

        return true;
    }

    /**
     * Hide and dispose the tray icon.
     */
    public void hide() {
        if (trayMenu != null) {
            trayMenu.dispose();
            trayMenu = null;
        }

        if (trayItem != null) {
            trayItem.dispose();
            trayItem = null;
        }

        if (currentIcon != null && currentIcon != baseIcon) {
            currentIcon.dispose();
            currentIcon = null;
        }

        log.debug("Tray icon hidden");
    }

    /**
     * Set a badge overlay on the tray icon.
     *
     * @param badge Badge type to display
     */
    public void setBadge(BadgeType badge) {
        if (this.currentBadge == badge) {
            return;
        }

        this.currentBadge = badge;
        updateIcon();

        log.debug("Badge set to: {}", badge);
    }

    /**
     * Clear any badge overlay.
     */
    public void clearBadge() {
        setBadge(BadgeType.NONE);
    }

    /**
     * Force the tray icon to be visible in the notification area.
     * Uses ITrayNotify::SetPreference (undocumented Windows API).
     *
     * @param visible true to force visible, false to reset to default
     */
    public void setForceVisible(boolean visible) {
        this.forceVisible = visible;

        if (trayItem != null) {
            applyForceVisible(visible);
        }
    }

    /**
     * Get the underlying TrayItem (for advanced usage).
     */
    public TrayItem getTrayItem() {
        return trayItem;
    }

    /**
     * Check if tray icon is currently shown.
     */
    public boolean isShown() {
        return trayItem != null && !trayItem.isDisposed();
    }

    /**
     * Dispose all resources.
     */
    public void dispose() {
        hide();
    }

    private void updateIcon() {
        if (trayItem == null || trayItem.isDisposed()) {
            return;
        }

        // Dispose previous composited icon
        if (currentIcon != null && currentIcon != baseIcon) {
            currentIcon.dispose();
        }

        if (currentBadge == BadgeType.NONE || baseIcon == null) {
            currentIcon = baseIcon;
        } else {
            currentIcon = createBadgedIcon(baseIcon, currentBadge);
        }

        if (currentIcon != null) {
            trayItem.setImage(currentIcon);
        } else {
            log.warn("No base icon for tray item '{}', tray icon will be empty", appName);
        }
    }

    private Image createBadgedIcon(Image base, BadgeType badge) {
        Rectangle bounds = base.getBounds();
        int width = bounds.width;
        int height = bounds.height;

        // Create new image
        Image result = new Image(display, width, height);
        GC gc = new GC(result);

        try {
            // Draw base icon
            gc.drawImage(base, 0, 0);

            // Calculate badge size and position (bottom-right corner)
            int badgeSize = (int) (Math.min(width, height) * BADGE_SIZE_RATIO);
            badgeSize = Math.max(badgeSize, 4);  // Minimum 4 pixels
            int x = width - badgeSize - 1;
            int y = height - badgeSize - 1;

            // Get badge color
            Color badgeColor = getBadgeColor(badge);
            if (badgeColor != null) {
                gc.setBackground(badgeColor);
                gc.setAntialias(SWT.ON);
                gc.fillOval(x, y, badgeSize, badgeSize);

                // Draw border for visibility
                gc.setForeground(display.getSystemColor(SWT.COLOR_WHITE));
                gc.setLineWidth(1);
                gc.drawOval(x, y, badgeSize - 1, badgeSize - 1);
            }

        } finally {
            gc.dispose();
        }

        return result;
    }

    private Color getBadgeColor(BadgeType badge) {
        return switch (badge) {
            case DOT_RED -> display.getSystemColor(SWT.COLOR_RED);
            case DOT_GREEN -> display.getSystemColor(SWT.COLOR_DARK_GREEN);
            case DOT_YELLOW -> display.getSystemColor(SWT.COLOR_YELLOW);
            case DOT_BLUE -> display.getSystemColor(SWT.COLOR_BLUE);
            case NONE -> null;
        };
    }

    private void applyForceVisible(boolean visible) {
        if (trayItem == null || trayItem.isDisposed()) {
            return;
        }

        // Get the message window handle and tray icon ID from SWT
        // TrayItem uses display.hwndMessage and its internal id field
        try {
            // Access internal fields via reflection (SWT doesn't expose these)
            java.lang.reflect.Field idField = TrayItem.class.getDeclaredField("id");
            idField.setAccessible(true);
            int uID = idField.getInt(trayItem);

            // display is in Widget (parent class), use getDisplay() instead
            Display itemDisplay = trayItem.getDisplay();

            java.lang.reflect.Field hwndField = Display.class.getDeclaredField("hwndMessage");
            hwndField.setAccessible(true);
            long hWnd = hwndField.getLong(itemDisplay);

            log.debug("applyForceVisible: hWnd={}, uID={}, visible={}", hWnd, uID, visible);

            boolean success;
            if (visible) {
                success = TrayNotify.forceVisible(hWnd, uID);
            } else {
                success = TrayNotify.resetVisibility(hWnd, uID);
            }

            if (success) {
                log.info("Tray icon force-visible set to: {}", visible);
            } else {
                log.warn("Failed to set tray icon force-visible to: {}", visible);
            }

        } catch (NoSuchFieldException | IllegalAccessException e) {
            log.error("Failed to access TrayItem internal fields for force-visible", e);
        }
    }
}
