package com.sodol.japp.subapps.versioner_sync_server;

import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Monitor frame for the Versioner sync server.
 * Shows connection status and provides connect/disconnect buttons.
 */
public class VersionerSyncServerFrame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final VersionerSyncServerSubapp subapp;

    // UI components
    private Label statusLabel;
    private Button connectButton;
    private Button disconnectButton;
    private Label errorLabel;

    // Colors
    private Color connectedColor;
    private Color disconnectedColor;

    public VersionerSyncServerFrame(VersionerSyncServerSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        createContent();
    }

    @Override
    public String getTitle() {
        return "Versioner Sync Server";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;  // Hidden by default
    }

    @Override
    public boolean getDefaultPinned() {
        return true;  // Persist across restarts
    }

    @Override
    public void createContent() {
        setLayout(new GridLayout(1, false));

        Display display = getDisplay();
        connectedColor = new Color(display, 0, 128, 0);     // Green
        disconnectedColor = new Color(display, 180, 0, 0);  // Red

        // Status row
        Composite statusRow = new Composite(this, SWT.NONE);
        statusRow.setLayout(new GridLayout(3, false));
        statusRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label statusPrefix = new Label(statusRow, SWT.NONE);
        statusPrefix.setText("Status:");

        statusLabel = new Label(statusRow, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Button row
        Composite buttonRow = new Composite(this, SWT.NONE);
        buttonRow.setLayout(new GridLayout(2, true));
        buttonRow.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        connectButton = new Button(buttonRow, SWT.PUSH);
        connectButton.setText("Connect");
        connectButton.setLayoutData(new GridData(100, SWT.DEFAULT));
        connectButton.addListener(SWT.Selection, e -> onConnect());

        disconnectButton = new Button(buttonRow, SWT.PUSH);
        disconnectButton.setText("Disconnect");
        disconnectButton.setLayoutData(new GridData(100, SWT.DEFAULT));
        disconnectButton.addListener(SWT.Selection, e -> onDisconnect());

        // Error row
        errorLabel = new Label(this, SWT.WRAP);
        errorLabel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        errorLabel.setForeground(disconnectedColor);

        updateStatus();

        // Dispose colors when frame is disposed
        addListener(SWT.Dispose, e -> {
            if (connectedColor != null && !connectedColor.isDisposed()) {
                connectedColor.dispose();
            }
            if (disconnectedColor != null && !disconnectedColor.isDisposed()) {
                disconnectedColor.dispose();
            }
        });
    }

    private void onConnect() {
        subapp.connectService();
        updateStatus();
    }

    private void onDisconnect() {
        subapp.disconnectService();
        updateStatus();
    }

    /**
     * Update the UI to reflect current connection status.
     * Called by subapp when connection state changes.
     */
    public void updateStatus() {
        if (statusLabel == null || statusLabel.isDisposed()) return;

        boolean connected = subapp.isConnected();

        if (connected) {
            statusLabel.setText("Connected");
            statusLabel.setForeground(connectedColor);
            errorLabel.setText("");
        } else {
            statusLabel.setText("Disconnected");
            statusLabel.setForeground(disconnectedColor);

            String error = subapp.getServer().getLastError();
            if (error != null) {
                errorLabel.setText("Error: " + error);
            } else {
                errorLabel.setText("");
            }
        }

        connectButton.setEnabled(!connected);
        disconnectButton.setEnabled(connected);

        statusLabel.getParent().layout(true);
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        // Update status when frame becomes visible
        boolean becameVisible = (newState == FrameState.ROUTED_FOREGROUND || newState == FrameState.ACTIVE_FOCUS)
                && (oldState == FrameState.STAGING || oldState == FrameState.ROUTED_BACKGROUND);

        if (becameVisible) {
            updateStatus();
        }
    }
}
