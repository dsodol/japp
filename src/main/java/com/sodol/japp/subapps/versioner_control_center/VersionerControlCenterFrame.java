package com.sodol.japp.subapps.versioner_control_center;

import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.ui.dstable.DSColumn;
import com.sodol.japp.ui.dstable.DSColumnType;
import com.sodol.japp.ui.dstable.DSTable;
import com.sodol.japp.ui.dstable.DSTableModel;
import com.sodol.japp.versioner.shared.FileRoot;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;

/**
 * Frame for the Versioner Control Center.
 * Shows connection status, file roots table, and add/edit buttons.
 */
public class VersionerControlCenterFrame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private enum Column { ID, NAME, DESCRIPTION, IGNORE }

    private final VersionerControlCenterSubapp subapp;

    // UI components
    private Label statusLabel;
    private Button connectButton;
    private Button disconnectButton;
    private DSTable<FileRoot> table;
    private Button addButton;
    private Button editButton;
    private Label errorLabel;

    // Data
    private List<FileRoot> roots = new ArrayList<>();

    // Colors
    private Color connectedColor;
    private Color connectingColor;
    private Color disconnectedColor;

    public VersionerControlCenterFrame(VersionerControlCenterSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        createContent();
    }

    @Override
    public String getTitle() {
        return "Versioner Control";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public boolean getDefaultPinned() {
        return true;
    }

    @Override
    public void createContent() {
        setLayout(new GridLayout(1, false));

        Display display = getDisplay();
        connectedColor = new Color(display, 0, 128, 0);      // Green
        connectingColor = new Color(display, 200, 150, 0);   // Orange
        disconnectedColor = new Color(display, 180, 0, 0);   // Red

        // Status row
        Composite statusRow = new Composite(this, SWT.NONE);
        statusRow.setLayout(new GridLayout(4, false));
        statusRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label statusPrefix = new Label(statusRow, SWT.NONE);
        statusPrefix.setText("Status:");

        statusLabel = new Label(statusRow, SWT.NONE);
        statusLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        connectButton = new Button(statusRow, SWT.PUSH);
        connectButton.setText("Connect");
        connectButton.addListener(SWT.Selection, e -> onConnect());

        disconnectButton = new Button(statusRow, SWT.PUSH);
        disconnectButton.setText("Disconnect");
        disconnectButton.addListener(SWT.Selection, e -> onDisconnect());

        // Table
        table = new DSTable<>(this, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        table.addColumn(new DSColumn(Column.ID, "ID", DSColumnType.TEXT, 50, false, null, null));
        table.addColumn(new DSColumn(Column.NAME, "Name", DSColumnType.TEXT, 120, false, null, null));
        table.addColumn(new DSColumn(Column.DESCRIPTION, "Description", DSColumnType.TEXT, 200, false, null, null));
        table.addColumn(new DSColumn(Column.IGNORE, "Ignore", DSColumnType.TEXT, 150, false, null, null));

        table.setModel(new DSTableModel<>() {
            @Override
            public List<FileRoot> getItems() {
                return roots;
            }

            @Override
            public Object getValue(FileRoot item, Enum<?> columnId) {
                return switch ((Column) columnId) {
                    case ID -> String.valueOf(item.getId());
                    case NAME -> item.getName();
                    case DESCRIPTION -> item.getDescription();
                    case IGNORE -> item.getIgnore();
                };
            }

            @Override
            public void setValue(FileRoot item, Enum<?> columnId, Object value) {
                // Read-only table
            }
        });

        // Enable edit button on selection
        table.getTable().addListener(SWT.Selection, e -> {
            boolean hasSelection = table.getSelection() != null;
            editButton.setEnabled(hasSelection && subapp.isConnected());
        });

        // Button row
        Composite buttonRow = new Composite(this, SWT.NONE);
        buttonRow.setLayout(new RowLayout(SWT.HORIZONTAL));
        buttonRow.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        addButton = new Button(buttonRow, SWT.PUSH);
        addButton.setText("Add Root...");
        addButton.addListener(SWT.Selection, e -> onAdd());

        editButton = new Button(buttonRow, SWT.PUSH);
        editButton.setText("Edit Root...");
        editButton.setEnabled(false);
        editButton.addListener(SWT.Selection, e -> onEdit());

        // Error row
        errorLabel = new Label(this, SWT.WRAP);
        errorLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        errorLabel.setForeground(disconnectedColor);

        updateStatus();

        // Dispose colors when frame is disposed
        addListener(SWT.Dispose, e -> {
            if (connectedColor != null && !connectedColor.isDisposed()) {
                connectedColor.dispose();
            }
            if (connectingColor != null && !connectingColor.isDisposed()) {
                connectingColor.dispose();
            }
            if (disconnectedColor != null && !disconnectedColor.isDisposed()) {
                disconnectedColor.dispose();
            }
        });
    }

    private void onConnect() {
        subapp.connectToServer();
    }

    private void onDisconnect() {
        subapp.disconnectFromServer();
        updateStatus();
        roots.clear();
        table.refresh();
    }

    private void onAdd() {
        FileRootEditDialog dlg = new FileRootEditDialog(getShell(), null);
        FileRoot result = dlg.open();

        if (result != null) {
            try {
                subapp.getClient().createRoot(result);
                refreshRoots();
            } catch (IOException e) {
                showError("Failed to create root: " + e.getMessage());
                log.error("Failed to create root", e);
            }
        }
    }

    private void onEdit() {
        FileRoot selected = table.getSelection();
        if (selected == null) return;

        FileRootEditDialog dlg = new FileRootEditDialog(getShell(), selected);
        FileRoot result = dlg.open();

        if (result != null) {
            try {
                subapp.getClient().updateRoot(result);
                refreshRoots();
            } catch (IOException e) {
                showError("Failed to update root: " + e.getMessage());
                log.error("Failed to update root", e);
            }
        }
    }

    // =========================================================================
    // Connection Callbacks (called from subapp via Display.asyncExec)
    // =========================================================================

    /**
     * Called when a connection attempt starts.
     */
    public void onConnecting(int attempt, int maxAttempts) {
        if (isDisposed()) return;

        String maxStr = maxAttempts == -1 ? "∞" : String.valueOf(maxAttempts);
        statusLabel.setText("Connecting... (" + attempt + "/" + maxStr + ")");
        statusLabel.setForeground(connectingColor);

        connectButton.setEnabled(false);
        disconnectButton.setEnabled(true);
        addButton.setEnabled(false);
        editButton.setEnabled(false);

        clearError();
        statusLabel.getParent().layout(true);
    }

    /**
     * Called when connection is established.
     */
    public void onConnected() {
        if (isDisposed()) return;

        statusLabel.setText("Connected to " + subapp.getServerUrl());
        statusLabel.setForeground(connectedColor);

        connectButton.setEnabled(false);
        disconnectButton.setEnabled(true);
        addButton.setEnabled(true);
        editButton.setEnabled(table.getSelection() != null);

        clearError();
        statusLabel.getParent().layout(true);

        refreshRoots();
    }

    /**
     * Called when disconnected.
     */
    public void onDisconnected(String reason) {
        if (isDisposed()) return;

        statusLabel.setText("Disconnected");
        statusLabel.setForeground(disconnectedColor);

        connectButton.setEnabled(true);
        disconnectButton.setEnabled(false);
        addButton.setEnabled(false);
        editButton.setEnabled(false);

        if (reason != null) {
            showError(reason);
        }

        roots.clear();
        table.refresh();
        statusLabel.getParent().layout(true);
    }

    /**
     * Called when retry is scheduled.
     */
    public void onRetryScheduled(long delayMs) {
        if (isDisposed()) return;

        long delaySec = delayMs / 1000;
        statusLabel.setText("Retry in " + delaySec + "s...");
        statusLabel.setForeground(connectingColor);
        statusLabel.getParent().layout(true);
    }

    // =========================================================================
    // Internal
    // =========================================================================

    private void refreshRoots() {
        if (!subapp.isConnected()) return;

        try {
            roots = subapp.getClient().getRoots();
            table.refresh();
            clearError();
        } catch (IOException e) {
            showError("Failed to load roots: " + e.getMessage());
            log.error("Failed to load roots", e);
        }
    }

    private void updateStatus() {
        if (statusLabel == null || statusLabel.isDisposed()) return;

        boolean connected = subapp.isConnected();
        boolean connecting = subapp.isConnecting();

        if (connected) {
            statusLabel.setText("Connected to " + subapp.getServerUrl());
            statusLabel.setForeground(connectedColor);
        } else if (connecting) {
            statusLabel.setText("Connecting...");
            statusLabel.setForeground(connectingColor);
        } else {
            statusLabel.setText("Disconnected");
            statusLabel.setForeground(disconnectedColor);
        }

        connectButton.setEnabled(!connected && !connecting);
        disconnectButton.setEnabled(connected || connecting);
        addButton.setEnabled(connected);
        editButton.setEnabled(connected && table.getSelection() != null);

        statusLabel.getParent().layout(true);
    }

    private void showError(String message) {
        if (errorLabel != null && !errorLabel.isDisposed()) {
            errorLabel.setText(message);
        }
    }

    private void clearError() {
        if (errorLabel != null && !errorLabel.isDisposed()) {
            errorLabel.setText("");
        }
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        boolean becameVisible = (newState == FrameState.ROUTED_FOREGROUND || newState == FrameState.ACTIVE_FOCUS)
                && (oldState == FrameState.STAGING || oldState == FrameState.ROUTED_BACKGROUND);

        if (becameVisible) {
            updateStatus();
            if (subapp.isConnected()) {
                refreshRoots();
            }
        }
    }
}
