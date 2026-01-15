package com.sodol.japp.core;

import com.sodol.japp.core.SectionedBar.SectionAlignment;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class BaseApp extends BaseApp_GUI_Foundation implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void main(String[] args) {
        new BaseApp().run(args);
    }

    @Override
    protected void init(String[] args) {
        super.init(args);

        // === Test code for SectionedBar ===
        addToolbarTestControls();
        addStatusBarTestText();
        addNotificationTestControls();
    }

    private void addToolbarTestControls() {
        // --- Use existing LEFT section (has test label from BaseApp_GUI_Foundation) ---
        Composite leftSection = toolbar.getLeftSection();

        Button refreshBtn = new Button(leftSection, SWT.PUSH);
        refreshBtn.setImage(iconCache.get(IconCache.REFRESH));
        refreshBtn.setToolTipText("Refresh");
        refreshBtn.addListener(SWT.Selection, e -> {
            log.info("Refresh clicked");
            statusBar.setText(1, "Refresh clicked at " + System.currentTimeMillis());
        });

        Button starBtn = new Button(leftSection, SWT.PUSH);
        starBtn.setImage(iconCache.get(IconCache.STAR));
        starBtn.setToolTipText("Star");
        starBtn.addListener(SWT.Selection, e -> {
            log.info("Star clicked");
            statusBar.setText(1, "Star clicked!");
        });

        // --- ADD a new LEFT section ---
        Composite newLeftSection = toolbar.addSection(SectionAlignment.LEFT);

        Button lockBtn = new Button(newLeftSection, SWT.TOGGLE);
        lockBtn.setImage(iconCache.get(IconCache.LOCK));
        lockBtn.setToolTipText("Toggle Lock");
        lockBtn.addListener(SWT.Selection, e -> {
            boolean locked = lockBtn.getSelection();
            lockBtn.setImage(iconCache.get(locked ? IconCache.UNLOCK : IconCache.LOCK));
            log.info("Lock toggled: {}", locked ? "UNLOCKED" : "LOCKED");
            statusBar.setText(0, locked ? "Unlocked" : "Locked");
        });

        Button settingsBtn = new Button(newLeftSection, SWT.PUSH);
        settingsBtn.setImage(iconCache.get(IconCache.SETTINGS));
        settingsBtn.setToolTipText("Settings");
        settingsBtn.addListener(SWT.Selection, e -> openOptionsDialog());

        // --- Use existing CENTER section ---
        Composite centerSection = toolbar.getCenterSection();

        Label centerLabel = new Label(centerSection, SWT.CENTER);
        centerLabel.setFont(toolbar.getFont());
        centerLabel.setText("← LEFT | CENTER (grabs space) | RIGHT →");

        // --- Use existing RIGHT section (has layoutCombo from BaseAppToolbar) ---
        Composite rightSection = toolbar.getRightSection();

        Button alertBtn = new Button(rightSection, SWT.PUSH);
        alertBtn.setImage(iconCache.get(IconCache.ALERT_RED));
        alertBtn.setToolTipText("Show alert");
        alertBtn.addListener(SWT.Selection, e -> {
            statusBar.setText(1, "ALERT! Something happened.");
        });

        // --- ADD a new RIGHT section ---
        Composite newRightSection = toolbar.addSection(SectionAlignment.RIGHT);

        Button terminalBtn = new Button(newRightSection, SWT.PUSH);
        terminalBtn.setImage(iconCache.get(IconCache.TERMINAL));
        terminalBtn.setToolTipText("Terminal");

        // Relayout toolbar and shell
        toolbar.layout(true, true);
        getShell().layout(true, true);
    }

    private void addStatusBarTestText() {
        // Section 0 (LEFT): Status indicator
        statusBar.setText(0, "Ready");

        // Section 1 (CENTER): Message area
        statusBar.setText(1, "Status bar CENTER section - messages appear here");

        // Section 2 (RIGHT): Info
        statusBar.setText(2, "v1.0");
    }

    private void addNotificationTestControls() {
        // Add notification test section to toolbar
        Composite notifSection = toolbar.addSection(SectionAlignment.RIGHT);

        // Toast notification button
        Button toastBtn = new Button(notifSection, SWT.PUSH);
        toastBtn.setText("Toast");
        toastBtn.setToolTipText("Show Windows 10+ toast notification");
        toastBtn.addListener(SWT.Selection, e -> {
            log.info("Testing toast notification...");
            showNotification("Test Notification", "This is a test toast from BaseApp!");
            statusBar.setText(1, "Toast sent! Check Action Center.");
        });

        // Critical notification button (immediate)
        Button criticalBtn = new Button(notifSection, SWT.PUSH);
        criticalBtn.setText("Critical");
        criticalBtn.setToolTipText("Show critical notification (toast + badge + force-visible)");
        criticalBtn.addListener(SWT.Selection, e -> {
            log.info("Showing critical notification...");
            showCriticalNotification("CRITICAL ALERT", "This is a critical notification!");
            statusBar.setText(1, "CRITICAL! Click tray icon to clear.");
        });

        toolbar.layout(true, true);
    }
}
