package com.sodol.dscw.subapps.redaktor;

import com.sodol.dscw.SingletonFrame;
import com.sodol.dscw.FrameId;
import com.sodol.dscw.FrameState;
import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.ui.HttpExchange;
import com.sodol.dscw.ui.HttpLogPanel;
import com.sodol.infra.SandboxRegistryVirtual;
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

    private static final FrameId FRAME_ID = FrameId.of(RedaktorMcpSubapp.class, RedaktorMcpMonitorFrame.class, "monitor");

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
    }

    @Override
    public FrameId getId() {
        return FRAME_ID;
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
    public void saveInnerUISettings() {
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = AppSettings2.load(new RedaktorMcpMonitorFrameSettings());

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
        if (subapp.isRunning()) {
            subapp.stopSubapp();
        } else {
            try {
                subapp.start();
            } catch (java.io.IOException e) {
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

            if (subapp.isRunning()) {
                statusLabel.setText("Running on port " + subapp.getSettings().getMcpPort());
            } else {
                statusLabel.setText("Stopped");
            }
            updateStartStopButton();
        });
    }

    private void updateStartStopButton() {
        if (startStopButton == null || startStopButton.isDisposed()) return;

        if (subapp.isRunning()) {
            startStopButton.setText("Stop");
        } else {
            startStopButton.setText("Start");
        }
    }

    private void updateRootsList() {
        if (rootsList == null || rootsList.isDisposed()) return;

        rootsList.removeAll();
        SandboxRegistryVirtual registry = subapp.getSandboxRegistry();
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

    public void addExchange(HttpExchange exchange) {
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
        if (newState == FrameState.ROUTED_VISIBLE) {
            // Sync with full history from subapp
            List<HttpExchange> history = subapp.getExchangeHistory();
            if (logPanel != null && !logPanel.isDisposed()) {
                logPanel.setExchanges(history);
            }

            // Update status and roots
            updateServerStatus();
            updateRootsList();

            log.debug("Redaktor monitor activated, synced {} exchanges", history.size());
        } else if (oldState == FrameState.ROUTED_VISIBLE) {
            log.debug("Redaktor monitor deactivated");
        }
    }
}
