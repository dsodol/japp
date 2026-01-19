package com.sodol.japp.subapps.redaktor;

import com.sodol.japp.core.*;

import com.sodol.infra.SandboxRegistryVirtual;
import com.sodol.japp.ui.HttpLogPanel;
import com.sodol.japp.ui.HttpLogPanel_HttpExchange;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;

/**
 * Monitoring frame for RedaktorMCP server.
 *
 * Displays:
 * - Server status (running/stopped, port)
 * - Start/Stop button
 * - Configured file roots
 * - HTTP exchange log (via HttpLogPanel)
 *
 * Hidden by default in staging. User shows via panel context menu.
 * On activation, syncs with full exchange history from subapp.
 */
public class RedaktorMcpMonitorFrame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());


    private final RedaktorMcpSubapp subapp;
    private RedaktorMcpMonitorFrameSettings settings;

    // UI components
    private Label statusLabel;
    private Button startStopButton;
    private org.eclipse.swt.widgets.List rootsList;
    private HttpLogPanel logPanel;

    public RedaktorMcpMonitorFrame(RedaktorMcpSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        createContent();
    }

    @Override
    public String getTitle() {
        return "Redaktor Monitor";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public void createContent() {
        settings = new RedaktorMcpMonitorFrameSettings();

        setLayout(new GridLayout(1, false));

        // Status row
        Composite statusRow = new Composite(this, SWT.NONE);
        statusRow.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        statusRow.setLayout(new GridLayout(4, false));

        Label label = new Label(statusRow, SWT.NONE);
        label.setText("Status:");

        statusLabel = new Label(statusRow, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        updateServerStatus();

        startStopButton = new Button(statusRow, SWT.PUSH);
        startStopButton.setLayoutData(new GridData(80, SWT.DEFAULT));
        updateStartStopButton();
        startStopButton.addListener(SWT.Selection, e -> toggleServer());

        // Separator
        Label sep1 = new Label(this, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep1.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Configured roots section
        Label rootsLabel = new Label(this, SWT.NONE);
        rootsLabel.setText("Configured roots:");

        rootsList = new org.eclipse.swt.widgets.List(this, SWT.BORDER | SWT.V_SCROLL);
        GridData rootsData = new GridData(SWT.FILL, SWT.TOP, true, false);
        rootsData.heightHint = 60;
        rootsList.setLayoutData(rootsData);
        updateRootsList();

        // Separator
        Label sep2 = new Label(this, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep2.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // HTTP log panel
        logPanel = new HttpLogPanel(this, SWT.NONE);
        logPanel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
    }

    // =========================================================================
    // Server Control
    // =========================================================================

    private void toggleServer() {

        if (subapp.server.isRunning()) {
            subapp.stopSubapp();
        } else {
            try {
                subapp.startService();
            } catch (Exception e) {
                log.error("Failed to start server: {}", e.getMessage());
            }
        }
        updateServerStatus();
        updateStartStopButton();

    }

    public void updateServerStatus() {

        if (statusLabel == null || statusLabel.isDisposed()) return;

        Display.getDefault().asyncExec(() -> {
            if (statusLabel.isDisposed()) return;

            if (subapp.server.isRunning()) {
                statusLabel.setText("Running on port " + subapp.getMcpSettingsCfg().getMcpPort());
            } else {
                statusLabel.setText("Stopped");
            }
            updateStartStopButton();
        });

    }

    private void updateStartStopButton() {

        if (startStopButton == null || startStopButton.isDisposed()) return;

        if (subapp.server.isRunning()) {
            startStopButton.setText("Stop");
        } else {
            startStopButton.setText("Start");
        }

    }

    private void updateRootsList() {

        if (rootsList == null || rootsList.isDisposed()) return;

        rootsList.removeAll();
        SandboxRegistryVirtual registry = subapp.server.getSandboxRegistry();
        if (registry != null) {
            for (String alias : registry.getAliases()) {
                rootsList.add("/" + alias);
            }
        }
        if (rootsList.getItemCount() == 0) {
            rootsList.add("(No roots configured)");
        }

    }

    // =========================================================================
    // Exchange Display
    // =========================================================================

    public void addExchange(HttpLogPanel_HttpExchange exchange) {
        if (logPanel != null && !logPanel.isDisposed()) {
            logPanel.addExchange(exchange);
        }
    }

    public void addInfoMessage(String message) {
        if (logPanel != null && !logPanel.isDisposed()) {
            logPanel.addInfoMessage(message);
        }
    }

    // =========================================================================
    // Lifecycle Callbacks
    // =========================================================================

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        // Became visible (tab selected): sync with subapp history

        boolean becameVisible = (newState == FrameState.ROUTED_FOREGROUND || newState == FrameState.ACTIVE_FOCUS)
                && (oldState == FrameState.STAGING || oldState == FrameState.ROUTED_BACKGROUND);

        if (becameVisible) {
            // Sync with full history from subapp
            List<HttpLogPanel_HttpExchange> history = subapp.server.getExchangeHistory();
            if (logPanel != null && !logPanel.isDisposed()) {
                logPanel.setExchanges(history);
            }

            // Update status and roots
            updateServerStatus();
            updateRootsList();

            log.debug("Redaktor monitor became visible, synced {} exchanges", history.size());
        }

    }
}
