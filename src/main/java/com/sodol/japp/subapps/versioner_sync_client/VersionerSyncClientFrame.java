package com.sodol.japp.subapps.versioner_sync_client;

import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.ui.dstable.DSColumn;
import com.sodol.japp.ui.dstable.DSColumnType;
import com.sodol.japp.ui.dstable.DSTable;
import com.sodol.japp.ui.dstable.DSTableModel;
import com.sodol.japp.versioner.shared.FileEntry;
import com.sodol.japp.versioner.shared.FileRoot;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Frame for the Versioner sync client.
 * Shows connection status, roots table with local path mappings,
 * and a reserved area for future sync status/log.
 */
public class VersionerSyncClientFrame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private enum Column { NAME, DESCRIPTION, IGNORE, LOCAL_PATH }

    private final VersionerSyncClientSubapp subapp;

    // UI components
    private Label statusLabel;
    private Button connectButton;
    private Button disconnectButton;
    private DSTable<FileRoot> table;
    private Button uploadButton;
    private Label errorLabel;
    private Composite reservedArea;

    // Data - view of cached roots from sync client
    private List<FileRoot> roots = new ArrayList<>();

    // Colors
    private Color connectedColor;
    private Color connectingColor;
    private Color disconnectedColor;

    public VersionerSyncClientFrame(VersionerSyncClientSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        createContent();
    }

    @Override
    public String getTitle() {
        return "Versioner Sync Client";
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

        table.addColumn(new DSColumn(Column.NAME, "Root Name", DSColumnType.TEXT, 150, false, null, null));
        table.addColumn(new DSColumn(Column.DESCRIPTION, "Description", DSColumnType.TEXT, 200, false, null, null));
        table.addColumn(new DSColumn(Column.IGNORE, "Ignore", DSColumnType.TEXT, 150, false, null, null));
        table.addColumn(new DSColumn(Column.LOCAL_PATH, "Local Path", DSColumnType.TEXT, 250, false, null, null));

        table.setModel(new DSTableModel<>() {
            @Override
            public List<FileRoot> getItems() {
                return roots;
            }

            @Override
            public Object getValue(FileRoot item, Enum<?> columnId) {
                return switch ((Column) columnId) {
                    case NAME -> item.getName();
                    case DESCRIPTION -> item.getDescription();
                    case IGNORE -> item.getIgnore();
                    case LOCAL_PATH -> {
                        Path localPath = subapp.getLocalPath(item.getId());
                        yield localPath != null ? localPath.toString() : "(not mapped)";
                    }
                };
            }

            @Override
            public void setValue(FileRoot item, Enum<?> columnId, Object value) {
                // Read-only table
            }
        });

        // Table selection listener
        table.getTable().addListener(SWT.Selection, e -> updateUploadButton());

        // Button row
        Composite buttonRow = new Composite(this, SWT.NONE);
        buttonRow.setLayout(new GridLayout(2, false));
        buttonRow.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        uploadButton = new Button(buttonRow, SWT.PUSH);
        uploadButton.setText("Upload File...");
        uploadButton.setEnabled(false);
        uploadButton.addListener(SWT.Selection, e -> onUpload());

        // Error row
        errorLabel = new Label(this, SWT.WRAP);
        errorLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        errorLabel.setForeground(disconnectedColor);

        // Reserved area for future sync status/log
        reservedArea = new Composite(this, SWT.BORDER);
        reservedArea.setLayout(new GridLayout(1, false));
        GridData reservedGd = new GridData(SWT.FILL, SWT.FILL, true, true);
        reservedGd.heightHint = 100;
        reservedArea.setLayoutData(reservedGd);

        Label reservedLabel = new Label(reservedArea, SWT.NONE);
        reservedLabel.setText("(Sync status area - reserved for future use)");
        reservedLabel.setForeground(display.getSystemColor(SWT.COLOR_GRAY));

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

    private void onUpload() {
        FileRoot selected = table.getSelection();
        if (selected == null) {
            showError("No root selected");
            return;
        }

        Path localPath = subapp.getLocalPath(selected.getId());
        if (localPath == null) {
            showError("Root is not mapped to a local path");
            return;
        }

        // Open file dialog starting at the root's local path
        FileDialog dialog = new FileDialog(getShell(), SWT.OPEN);
        dialog.setText("Select File to Upload");
        dialog.setFilterPath(localPath.toString());

        String selectedFile = dialog.open();
        if (selectedFile == null) {
            return;  // User cancelled
        }

        Path filePath = Path.of(selectedFile);

        // Verify file is within the root's local path
        if (!filePath.startsWith(localPath)) {
            showError("File must be within the root's local path: " + localPath);
            return;
        }

        // Upload the file
        try {
            FileEntry entry = subapp.getSyncClient().uploadFile(selected.getId(), filePath, localPath);
            clearError();
            log.info("Uploaded file: {} (id={})", entry.getRelativePath(), entry.getId());

            // Show success in reserved area or status
            MessageBox msgBox = new MessageBox(getShell(), SWT.ICON_INFORMATION | SWT.OK);
            msgBox.setText("Upload Successful");
            msgBox.setMessage("Uploaded: " + entry.getRelativePath() + "\nSize: " + entry.getSizeBytes() + " bytes");
            msgBox.open();

        } catch (IOException e) {
            log.error("Upload failed: {}", e.getMessage(), e);
            showError("Upload failed: " + e.getMessage());
        }
    }

    private void updateUploadButton() {
        if (uploadButton == null || uploadButton.isDisposed()) return;

        boolean connected = subapp.isConnected();
        FileRoot selected = table.getSelection();
        boolean hasMappedSelection = selected != null && subapp.getLocalPath(selected.getId()) != null;

        uploadButton.setEnabled(connected && hasMappedSelection);
    }

    // =========================================================================
    // Connection Callbacks (called from subapp via Display.asyncExec)
    // =========================================================================

    /**
     * Called when a connection attempt starts.
     */
    public void onConnecting(int attempt) {
        if (isDisposed()) return;

        statusLabel.setText("Connecting... (attempt " + attempt + ")");
        statusLabel.setForeground(connectingColor);

        connectButton.setEnabled(false);
        disconnectButton.setEnabled(true);
        uploadButton.setEnabled(false);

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

        clearError();
        statusLabel.getParent().layout(true);

        refreshRoots();
        updateUploadButton();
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
        uploadButton.setEnabled(false);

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

    /**
     * Called when roots have changed on the server.
     */
    public void onRootsChanged() {
        if (isDisposed()) return;

        refreshRoots();
    }

    // =========================================================================
    // Internal
    // =========================================================================

    private void refreshRoots() {
        if (subapp.getSyncClient() == null) {
            roots.clear();
        } else {
            roots = new ArrayList<>(subapp.getSyncClient().getCachedRoots());
        }
        table.refresh();
        clearError();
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
