package com.sodol.japp.subapps.versioner_sync_client;

import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_No_UI_Gen;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.StartableStoppableServiceCfgUI;
import com.sodol.japp.versioner.shared.FileRoot;
import com.sodol.japp.versioner.sync_client.SyncClientListener;
import com.sodol.japp.versioner.sync_client.VersionerSyncClient;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.TableEditor;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Subapp for the Versioner sync client.
 * Connects to VersionerSyncServer, maintains root-to-local-path mappings,
 * and stays connected via permanent long-poll for change notifications.
 */
public class VersionerSyncClientSubapp extends Subapp implements DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Connection settings
    @DS_ORM
    protected String serverUrl = "http://192.168.1.55:8090";

    // Auto-connect flag (handled by custom UI)
    @DS_ORM
    @DS_No_UI_Gen
    protected boolean autoConnect = false;

    // Root ID -> local path mappings
    @DS_ORM(elementClass = RootMappingCfg.class)
    @DS_No_UI_Gen
    protected Map<Integer, RootMappingCfg> rootMappings = new LinkedHashMap<>();

    // Sync client
    private VersionerSyncClient syncClient;

    // Monitor frame (singleton)
    private VersionerSyncClientFrame frame;

    public VersionerSyncClientSubapp(App app) {
        super(app);
    }

    // =========================================================================
    // Subapp Lifecycle
    // =========================================================================

    @Override
    public void initSubapp() {
        this.loadCfg();

        createFrame();

        if (autoConnect) {
            connectToServer();
        }

        log.debug("VersionerSyncClientSubapp initialized");
    }

    @Override
    public void stopSubapp() {
        disconnectFromServer();
        log.debug("VersionerSyncClientSubapp stopped");
    }

    @Override
    public void saveSubapp() {
        this.saveCfg();
    }

    // =========================================================================
    // Connection Control
    // =========================================================================

    public void connectToServer() {
        if (syncClient != null) {
            syncClient.disconnect();
        }

        syncClient = new VersionerSyncClient(serverUrl);
        syncClient.setListener(new SyncClientListener() {
            @Override
            public void onConnecting(int attempt) {
                notifyFrame("onConnecting", attempt);
            }

            @Override
            public void onConnected() {
                notifyFrame("onConnected");
            }

            @Override
            public void onDisconnected(String reason) {
                notifyFrame("onDisconnected", reason);
            }

            @Override
            public void onRetryScheduled(long delayMs) {
                notifyFrame("onRetryScheduled", delayMs);
            }

            @Override
            public void onRootsChanged() {
                notifyFrame("onRootsChanged");
            }
        });

        syncClient.connect();
    }

    private void notifyFrame(String event, Object... args) {
        Display.getDefault().asyncExec(() -> {
            if (frame != null && !frame.isDisposed()) {
                switch (event) {
                    case "onConnecting" -> frame.onConnecting((int) args[0]);
                    case "onConnected" -> frame.onConnected();
                    case "onDisconnected" -> frame.onDisconnected(args.length > 0 ? (String) args[0] : null);
                    case "onRetryScheduled" -> frame.onRetryScheduled((long) args[0]);
                    case "onRootsChanged" -> frame.onRootsChanged();
                }
            }
        });
    }

    public void disconnectFromServer() {
        if (syncClient != null) {
            syncClient.disconnect();
            syncClient = null;
        }
    }

    public boolean isConnected() {
        return syncClient != null && syncClient.isConnected();
    }

    public boolean isConnecting() {
        return syncClient != null && syncClient.isConnecting();
    }

    public VersionerSyncClient getSyncClient() {
        return syncClient;
    }

    public String getServerUrl() {
        return serverUrl;
    }

    // =========================================================================
    // Mappings
    // =========================================================================

    /**
     * Get the local path mapped to a root ID.
     * Returns null if no mapping exists.
     */
    public Path getLocalPath(int rootId) {
        RootMappingCfg mapping = rootMappings.get(rootId);
        return mapping != null ? mapping.getLocalPath() : null;
    }

    /**
     * Get the local path mapped to a root.
     * Returns null if no mapping exists.
     */
    public Path getLocalPath(FileRoot root) {
        return getLocalPath(root.getId());
    }

    /**
     * Set the local path for a root ID.
     */
    public void setLocalPath(int rootId, Path localPath) {
        if (localPath == null) {
            rootMappings.remove(rootId);
        } else {
            rootMappings.put(rootId, new RootMappingCfg(localPath));
        }
    }

    /**
     * Get all root mappings.
     */
    public Map<Integer, RootMappingCfg> getRootMappings() {
        return rootMappings;
    }

    // =========================================================================
    // Frame
    // =========================================================================

    private void createFrame() {
        frame = new VersionerSyncClientFrame(this);
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame == this.frame) {
            log.debug("Sync client frame hidden");
        }
    }

    @Override
    public int getCleanupAgeDays() {
        return 0;
    }

    // =========================================================================
    // Options Dialog
    // =========================================================================

    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        return new SyncClientOptionsCfgUI(parent, this);
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        SyncClientOptionsCfgUI optionsUI = (SyncClientOptionsCfgUI) cfgUI;
        this.autoConnect = optionsUI.isAutoConnect();

        // Apply mappings from UI
        optionsUI.applyMappings();

        boolean wasConnected = isConnected();
        disconnectFromServer();

        cfgUI.apply();

        this.saveCfg();

        if (wasConnected) {
            connectToServer();
        }
    }

    // =========================================================================
    // Custom Options UI
    // =========================================================================

    private static class SyncClientOptionsCfgUI extends CfgUI {

        private final VersionerSyncClientSubapp subapp;
        private final StartableStoppableServiceCfgUI serviceUI;
        private final CfgUI settingsUI;
        private final Table mappingsTable;
        private final Map<Integer, Text> pathTextFields = new LinkedHashMap<>();

        SyncClientOptionsCfgUI(Composite parent, VersionerSyncClientSubapp subapp) {
            super(new Composite(parent, SWT.NONE));
            this.subapp = subapp;

            getPanel().setLayout(new GridLayout(1, false));
            getPanel().setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

            boolean connected = subapp.isConnected();

            // Service control (Connect/Disconnect buttons + auto-connect checkbox)
            serviceUI = new StartableStoppableServiceCfgUI(getPanel());
            serviceUI.setAutoStart(subapp.autoConnect);
            serviceUI.getStartButton().setText("Connect");
            serviceUI.getStopButton().setText("Disconnect");
            serviceUI.getStartButton().setEnabled(!connected);
            serviceUI.getStopButton().setEnabled(connected);

            // Auto-generated settings UI for serverUrl
            settingsUI = CfgEditUtils.generateUIFromCfg(getPanel(), "Server Settings", subapp);
            settingsUI.getPanel().setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
            settingsUI.setEnabled(!connected);

            // Mappings section
            Group mappingsGroup = new Group(getPanel(), SWT.NONE);
            mappingsGroup.setText("Root Mappings");
            mappingsGroup.setLayout(new GridLayout(1, false));
            mappingsGroup.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

            // Mappings table
            mappingsTable = new Table(mappingsGroup, SWT.BORDER | SWT.FULL_SELECTION);
            mappingsTable.setHeaderVisible(true);
            mappingsTable.setLinesVisible(true);
            GridData tableGd = new GridData(SWT.FILL, SWT.FILL, true, true);
            tableGd.heightHint = 150;
            mappingsTable.setLayoutData(tableGd);

            TableColumn idCol = new TableColumn(mappingsTable, SWT.NONE);
            idCol.setText("ID");
            idCol.setWidth(50);

            TableColumn nameCol = new TableColumn(mappingsTable, SWT.NONE);
            nameCol.setText("Root Name");
            nameCol.setWidth(120);

            TableColumn pathCol = new TableColumn(mappingsTable, SWT.NONE);
            pathCol.setText("Local Path");
            pathCol.setWidth(300);

            // Populate mappings from sync client cached roots
            populateMappings();

            // Wire buttons
            serviceUI.getStartButton().addListener(SWT.Selection, e -> {
                serviceUI.getStartButton().setEnabled(false);
                serviceUI.getStopButton().setEnabled(true);
                settingsUI.setEnabled(false);
                subapp.connectToServer();
            });

            serviceUI.getStopButton().addListener(SWT.Selection, e -> {
                serviceUI.getStartButton().setEnabled(true);
                serviceUI.getStopButton().setEnabled(false);
                settingsUI.setEnabled(true);
                subapp.disconnectFromServer();
            });
        }

        private void populateMappings() {
            mappingsTable.removeAll();
            pathTextFields.clear();

            // Get roots from sync client if connected
            if (subapp.getSyncClient() != null && subapp.isConnected()) {
                for (FileRoot root : subapp.getSyncClient().getCachedRoots()) {
                    TableItem item = new TableItem(mappingsTable, SWT.NONE);
                    item.setText(0, String.valueOf(root.getId()));
                    item.setText(1, root.getName() != null ? root.getName() : "");

                    Path localPath = subapp.getLocalPath(root.getId());
                    item.setText(2, localPath != null ? localPath.toString() : "");

                    item.setData("rootId", root.getId());
                }
            } else {
                // Show existing mappings even when not connected
                for (Map.Entry<Integer, RootMappingCfg> entry : subapp.getRootMappings().entrySet()) {
                    TableItem item = new TableItem(mappingsTable, SWT.NONE);
                    item.setText(0, String.valueOf(entry.getKey()));
                    item.setText(1, "(not connected)");
                    item.setText(2, entry.getValue().getLocalPath() != null
                            ? entry.getValue().getLocalPath().toString() : "");
                    item.setData("rootId", entry.getKey());
                }
            }

            // Add table editor for local path column
            addTableEditor();
        }

        private void addTableEditor() {
            TableEditor editor = new TableEditor(mappingsTable);
            editor.horizontalAlignment = SWT.LEFT;
            editor.grabHorizontal = true;

            mappingsTable.addListener(SWT.MouseDoubleClick, event -> {
                // Find clicked item
                TableItem[] selection = mappingsTable.getSelection();
                if (selection.length == 0) return;

                TableItem item = selection[0];
                int rootId = (int) item.getData("rootId");

                // Open directory chooser
                DirectoryDialog dlg = new DirectoryDialog(mappingsTable.getShell());
                dlg.setText("Select Local Directory for Root");
                dlg.setMessage("Choose the local directory to map to root: " + item.getText(1));

                Path currentPath = subapp.getLocalPath(rootId);
                if (currentPath != null) {
                    dlg.setFilterPath(currentPath.toString());
                }

                String selected = dlg.open();
                if (selected != null) {
                    item.setText(2, selected);
                    item.setData("newPath", selected);
                }
            });
        }

        boolean isAutoConnect() {
            return serviceUI.isAutoStart();
        }

        void applyMappings() {
            // Update mappings from table
            for (TableItem item : mappingsTable.getItems()) {
                int rootId = (int) item.getData("rootId");
                String newPath = (String) item.getData("newPath");

                if (newPath != null) {
                    subapp.setLocalPath(rootId, Path.of(newPath));
                }
            }
        }

        @Override
        public void apply() {
            settingsUI.apply();
        }
    }
}
