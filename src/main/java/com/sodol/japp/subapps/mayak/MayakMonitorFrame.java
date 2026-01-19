package com.sodol.japp.subapps.mayak;

import com.sodol.dscw.mcp.generic.McpContext;
import com.sodol.dscw.mcp.generic.McpServerProxy;
import com.sodol.dscw.mcp.generic.ProxyRegistrationStore;
import com.sodol.dscw.mcp.generic.ProxyRegistrationStore.ContextData;
import com.sodol.dscw.mcp.generic.ProxyRegistrationStore.Registration;
import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Monitoring frame for Mayak proxy.
 *
 * Displays:
 * - Start/Stop controls with status indicator and uptime
 * - Tree-table of registered backends and their contexts
 * - Tools detail table for selected context
 *
 * Refreshes every 1 second when visible.
 */
public class MayakMonitorFrame extends SingletonFrame {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private MayakMonitorFrameSettings settings;

    // Tree column indices
    private static final int COL_NAME = 0;
    private static final int COL_HEALTH = 1;
    private static final int COL_ADDRESS = 2;
    private static final int COL_URL = 3;
    private static final int COL_TOOLS = 4;
    private static final int COL_SESSIONS = 5;
    private static final int COL_REQUESTS = 6;

    private final MayakSubapp subapp;

    // Toolbar UI
    private Button startButton;
    private Button stopButton;
    private Label statusIndicator;
    private Label statusText;
    private Label uptimeLabel;

    // Main content
    private SashForm sashForm;
    private Tree backendsTree;
    private Label toolsHeader;
    private Table toolsTable;

    // Colors
    private Color colorGreen;
    private Color colorRed;
    private Color colorGray;

    // Refresh state
    private boolean refreshScheduled = false;

    // Track selected context for tools display
    private String selectedBackendName;
    private int selectedContextIndex = -1;

    public MayakMonitorFrame(MayakSubapp subapp) {
        super(subapp);
        this.subapp = subapp;
        createContent();
    }


    @Override
    public String getTitle() {
        return "Mayak Proxy";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void saveInnerUISettings() {
        if (sashForm != null && !sashForm.isDisposed()) {
            int[] weights = sashForm.getWeights();
            if (weights.length == 2) {
                settings.setBackendsWeight(weights[0]);
                settings.setToolsWeight(weights[1]);
            }
        }
    }

    @Override
    public void createContent() {
        settings = new MayakMonitorFrameSettings();

        setLayout(new GridLayout(1, false));

        // Initialize colors
        Display display = getDisplay();
        colorGreen = new Color(display, 0, 160, 0);
        colorRed = new Color(display, 200, 0, 0);
        colorGray = new Color(display, 128, 128, 128);

        createToolbar();
        createMainContent();
        setupDisposeListener();

        // Initial update
        updateStatus();
    }

    // =========================================================================
    // UI Creation
    // =========================================================================

    private void createToolbar() {
        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        toolbar.setLayout(new GridLayout(6, false));

        // Start button
        startButton = new Button(toolbar, SWT.PUSH);
        startButton.setText("\u25B6 Start");
        startButton.setLayoutData(new GridData(80, SWT.DEFAULT));
        startButton.addListener(SWT.Selection, e -> {
            subapp.startServer();
            updateStatus();
            refreshBackendsTree();
        });

        // Stop button
        stopButton = new Button(toolbar, SWT.PUSH);
        stopButton.setText("\u25A0 Stop");
        stopButton.setLayoutData(new GridData(80, SWT.DEFAULT));
        stopButton.addListener(SWT.Selection, e -> {
            subapp.stopServer();
            updateStatus();
            refreshBackendsTree();
        });

        // Spacer
        Label spacer = new Label(toolbar, SWT.NONE);
        spacer.setLayoutData(new GridData(20, SWT.DEFAULT));

        // Status indicator
        statusIndicator = new Label(toolbar, SWT.NONE);
        statusIndicator.setText("\u25CF");  // Bullet
        statusIndicator.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        // Status text
        statusText = new Label(toolbar, SWT.NONE);
        statusText.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        // Uptime label
        uptimeLabel = new Label(toolbar, SWT.NONE);
        uptimeLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, true, false));
    }

    private void createMainContent() {
        sashForm = new SashForm(this, SWT.VERTICAL);
        sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        createBackendsTree(sashForm);
        createToolsPanel(sashForm);

        // Restore sash weights from settings
        sashForm.setWeights(new int[]{settings.getBackendsWeight(), settings.getToolsWeight()});
    }

    private void createBackendsTree(Composite parent) {
        backendsTree = new Tree(parent, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        backendsTree.setHeaderVisible(true);
        backendsTree.setLinesVisible(true);

        // Create columns
        TreeColumn colName = new TreeColumn(backendsTree, SWT.LEFT);
        colName.setText("Name");
        colName.setWidth(140);

        TreeColumn colHealth = new TreeColumn(backendsTree, SWT.CENTER);
        colHealth.setText("Health");
        colHealth.setWidth(60);

        TreeColumn colAddress = new TreeColumn(backendsTree, SWT.LEFT);
        colAddress.setText("Address");
        colAddress.setWidth(100);

        TreeColumn colUrl = new TreeColumn(backendsTree, SWT.LEFT);
        colUrl.setText("URL");
        colUrl.setWidth(350);

        TreeColumn colTools = new TreeColumn(backendsTree, SWT.RIGHT);
        colTools.setText("T");
        colTools.setWidth(40);
        colTools.setToolTipText("Tools");

        TreeColumn colSessions = new TreeColumn(backendsTree, SWT.RIGHT);
        colSessions.setText("S");
        colSessions.setWidth(40);
        colSessions.setToolTipText("Sessions");

        TreeColumn colRequests = new TreeColumn(backendsTree, SWT.RIGHT);
        colRequests.setText("Req");
        colRequests.setWidth(60);
        colRequests.setToolTipText("Requests");

        // Selection listener
        backendsTree.addListener(SWT.Selection, e -> {
            TreeItem item = (TreeItem) e.item;
            if (item == null) return;

            TreeItem parentItem = item.getParentItem();
            if (parentItem == null) {
                // Backend row selected
                selectedBackendName = null;
                selectedContextIndex = -1;
                updateToolsTable(null, -1);
            } else {
                // Context row selected
                selectedBackendName = (String) parentItem.getData("backendName");
                selectedContextIndex = (Integer) item.getData("contextIndex");
                updateToolsTable(selectedBackendName, selectedContextIndex);
            }
        });

        // Context menu for copying URL
        Menu contextMenu = new Menu(backendsTree);
        MenuItem copyUrlItem = new MenuItem(contextMenu, SWT.PUSH);
        copyUrlItem.setText("Copy URL");
        copyUrlItem.addListener(SWT.Selection, e -> {
            TreeItem[] selection = backendsTree.getSelection();
            if (selection.length > 0) {
                String url = selection[0].getText(COL_URL);
                if (url != null && !url.isEmpty()) {
                    Clipboard clipboard = new Clipboard(getDisplay());
                    clipboard.setContents(
                        new Object[]{url},
                        new Transfer[]{TextTransfer.getInstance()}
                    );
                    clipboard.dispose();
                }
            }
        });
        backendsTree.setMenu(contextMenu);
    }

    private void createToolsPanel(Composite parent) {
        Composite toolsPanel = new Composite(parent, SWT.NONE);
        toolsPanel.setLayout(new GridLayout(1, false));

        // Header
        toolsHeader = new Label(toolsPanel, SWT.NONE);
        toolsHeader.setText("Tools: Select a context");
        toolsHeader.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        // Tools table
        toolsTable = new Table(toolsPanel, SWT.BORDER | SWT.FULL_SELECTION);
        toolsTable.setHeaderVisible(true);
        toolsTable.setLinesVisible(true);
        toolsTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        TableColumn colToolName = new TableColumn(toolsTable, SWT.LEFT);
        colToolName.setText("Name");
        colToolName.setWidth(180);

        TableColumn colToolDesc = new TableColumn(toolsTable, SWT.LEFT);
        colToolDesc.setText("Description");
        colToolDesc.setWidth(400);
    }

    private void setupDisposeListener() {
        addDisposeListener(e -> {
            if (colorGreen != null && !colorGreen.isDisposed()) {
                colorGreen.dispose();
            }
            if (colorRed != null && !colorRed.isDisposed()) {
                colorRed.dispose();
            }
            if (colorGray != null && !colorGray.isDisposed()) {
                colorGray.dispose();
            }
        });
    }

    // =========================================================================
    // Status Updates
    // =========================================================================

    public void updateStatus() {
        if (isDisposed()) return;

        Display.getDefault().asyncExec(() -> {
            if (isDisposed()) return;
            if (statusIndicator == null || statusIndicator.isDisposed()) return;

            boolean running = subapp.getServer().isRunning();

            if (running) {
                statusIndicator.setForeground(colorGreen);
                statusText.setText("Running on port " + subapp.getMayakProxySettingsCfg().getMcpPort());
                updateUptime();
            } else {
                statusIndicator.setForeground(colorRed);
                statusText.setText("Stopped");
                uptimeLabel.setText("");
            }

            startButton.setEnabled(!running);
            stopButton.setEnabled(running);

            // Trigger layout to adjust to new text sizes
            statusText.getParent().layout(true);
        });
    }

    private void updateUptime() {
        if (isDisposed()) return;

        McpServerProxy proxy = subapp.getServer();
        if (proxy == null) {
            uptimeLabel.setText("");
            return;
        }

        Instant startTime = proxy.getStartTime();
        if (startTime == null) {
            uptimeLabel.setText("");
            return;
        }

        Duration d = Duration.between(startTime, Instant.now());
        long hours = d.toHours();
        long minutes = d.toMinutesPart();
        long seconds = d.toSecondsPart();

        String uptimeStr;
        if (hours > 0) {
            uptimeStr = String.format("Uptime: %dh %dm", hours, minutes);
        } else if (minutes > 0) {
            uptimeStr = String.format("Uptime: %dm %ds", minutes, seconds);
        } else {
            uptimeStr = String.format("Uptime: %ds", seconds);
        }
        uptimeLabel.setText(uptimeStr);
    }

    // =========================================================================
    // Tree Refresh
    // =========================================================================

    private void refreshBackendsTree() {
        if (isDisposed()) return;
        if (backendsTree == null || backendsTree.isDisposed()) return;

        McpServerProxy proxy = subapp.getServer();

        // Remember expanded state
        java.util.Set<String> expandedBackends = new java.util.HashSet<>();
        for (TreeItem item : backendsTree.getItems()) {
            if (item.getExpanded()) {
                String name = (String) item.getData("backendName");
                if (name != null) expandedBackends.add(name);
            }
        }

        // Remember selection
        String prevSelectedBackend = selectedBackendName;
        int prevSelectedContext = selectedContextIndex;

        backendsTree.removeAll();

        if (proxy == null) {
            // Proxy not running - show placeholder
            TreeItem placeholder = new TreeItem(backendsTree, SWT.NONE);
            placeholder.setText(COL_NAME, "(Proxy not running)");
            placeholder.setForeground(colorGray);
            return;
        }

        // Get data
        ProxyRegistrationStore store = proxy.getRegistrationStore();
        Map<String, Registration> backends = store.getAll();
        Map<String, String> health = proxy.getBackendHealth();
        Map<String, McpContext> contexts = proxy.getContexts();

        if (backends.isEmpty()) {
            TreeItem placeholder = new TreeItem(backendsTree, SWT.NONE);
            placeholder.setText(COL_NAME, "(No backends registered)");
            placeholder.setForeground(colorGray);
            return;
        }

        // Build tree
        for (Registration reg : backends.values()) {
            String backendName = reg.name();
            TreeItem backendItem = new TreeItem(backendsTree, SWT.NONE);
            backendItem.setData("backendName", backendName);

            // Backend row data
            backendItem.setText(COL_NAME, backendName);

            String healthStatus = health.getOrDefault(backendName, "UNKNOWN");
            if ("HEALTHY".equals(healthStatus)) {
                backendItem.setText(COL_HEALTH, "\u25CF");  // Green bullet
                backendItem.setForeground(COL_HEALTH, colorGreen);
            } else if ("UNHEALTHY".equals(healthStatus)) {
                backendItem.setText(COL_HEALTH, "\u25CF");  // Red bullet
                backendItem.setForeground(COL_HEALTH, colorRed);
            } else {
                backendItem.setText(COL_HEALTH, "?");
                backendItem.setForeground(COL_HEALTH, colorGray);
            }

            backendItem.setText(COL_ADDRESS, reg.address());
            backendItem.setText(COL_URL, "");  // URL is for context rows

            // Sum totals across all contexts
            int totalTools = 0;
            int totalSessions = 0;
            long totalRequests = 0;

            List<ContextData> ctxDataList = reg.contexts();
            for (int i = 0; i < ctxDataList.size(); i++) {
                ContextData ctxData = ctxDataList.get(i);

                // Proxy context name
                String proxyCtxName = ctxData.name().isEmpty()
                    ? backendName
                    : backendName + "/" + ctxData.name();

                McpContext ctx = contexts.get(proxyCtxName);

                int toolCount = ctxData.tools().size();
                int sessions = ctx != null ? ctx.getSessionCount() : 0;
                long requests = ctx != null ? ctx.getRequestCount() : 0;

                totalTools += toolCount;
                totalSessions += sessions;
                totalRequests += requests;

                // Context row
                TreeItem ctxItem = new TreeItem(backendItem, SWT.NONE);
                ctxItem.setData("backendName", backendName);
                ctxItem.setData("contextIndex", i);

                String displayName = ctxData.name().isEmpty() ? "(default)" : ctxData.name();
                ctxItem.setText(COL_NAME, displayName);
                ctxItem.setText(COL_HEALTH, "");  // Health is for backend rows
                ctxItem.setText(COL_ADDRESS, "");  // Address is for backend rows

                // Context URL (from actual proxy context)
                String extUrl = subapp.getMayakProxySettingsCfg().getExternalUrl();
                String ctxName = ctxData.name().isEmpty()
                    ? backendName
                    : backendName + "/" + ctxData.name();
                McpServerProxy proxyServer = subapp.getServer();
                McpContext mcpCtx = proxyServer != null ? proxyServer.getContexts().get(ctxName) : null;
                String ctxPath = mcpCtx != null
                    ? extUrl + mcpCtx.getPath()
                    : extUrl + "/" + ctxName + "/mcp";
                ctxItem.setText(COL_URL, ctxPath);

                ctxItem.setText(COL_TOOLS, String.valueOf(toolCount));
                ctxItem.setText(COL_SESSIONS, String.valueOf(sessions));
                ctxItem.setText(COL_REQUESTS, String.valueOf(requests));
            }

            // Backend totals
            backendItem.setText(COL_TOOLS, String.valueOf(totalTools));
            backendItem.setText(COL_SESSIONS, String.valueOf(totalSessions));
            backendItem.setText(COL_REQUESTS, String.valueOf(totalRequests));

            // Restore expanded state
            if (expandedBackends.contains(backendName)) {
                backendItem.setExpanded(true);
            }
        }

        // Restore selection
        if (prevSelectedBackend != null && prevSelectedContext >= 0) {
            restoreSelection(prevSelectedBackend, prevSelectedContext);
        }
    }

    private void restoreSelection(String backendName, int contextIndex) {
        for (TreeItem backendItem : backendsTree.getItems()) {
            String name = (String) backendItem.getData("backendName");
            if (backendName.equals(name)) {
                for (TreeItem ctxItem : backendItem.getItems()) {
                    Integer idx = (Integer) ctxItem.getData("contextIndex");
                    if (idx != null && idx == contextIndex) {
                        backendsTree.setSelection(ctxItem);
                        return;
                    }
                }
            }
        }
    }

    // =========================================================================
    // Tools Table
    // =========================================================================

    private void updateToolsTable(String backendName, int contextIndex) {
        if (isDisposed()) return;
        if (toolsTable == null || toolsTable.isDisposed()) return;

        toolsTable.removeAll();

        if (backendName == null || contextIndex < 0) {
            toolsHeader.setText("Tools: Select a context");
            return;
        }

        McpServerProxy proxy = subapp.getServer();
        if (proxy == null) {
            toolsHeader.setText("Tools: Proxy not running");
            return;
        }

        Registration reg = proxy.getRegistrationStore().get(backendName);
        if (reg == null || contextIndex >= reg.contexts().size()) {
            toolsHeader.setText("Tools: Context not found");
            return;
        }

        ContextData ctxData = reg.contexts().get(contextIndex);
        String displayName = ctxData.name().isEmpty() ? "(default)" : ctxData.name();
        toolsHeader.setText("Tools: " + backendName + " / " + displayName);

        for (var tool : ctxData.tools()) {
            TableItem item = new TableItem(toolsTable, SWT.NONE);
            item.setText(0, tool.name());
            item.setText(1, tool.description() != null ? tool.description() : "");
        }
    }

    // =========================================================================
    // Refresh Timer
    // =========================================================================

    private void scheduleRefresh() {
        if (isDisposed() || refreshScheduled) return;
        refreshScheduled = true;

        getDisplay().timerExec(1000, () -> {
            refreshScheduled = false;
            if (isDisposed()) return;

            refreshAll();
            scheduleRefresh();
        });
    }

    private void stopRefresh() {
        refreshScheduled = false;
    }

    private void refreshAll() {
        if (isDisposed()) return;

        updateStatus();
        refreshBackendsTree();
        // Tools table is only updated on selection change, not on timer
    }

    // =========================================================================
    // Lifecycle Callbacks
    // =========================================================================


    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ROUTED_FOREGROUND) {
            updateStatus();
            refreshBackendsTree();
            scheduleRefresh();
            log.debug("Mayak monitor activated, refresh started");
        } else if (oldState == FrameState.ROUTED_FOREGROUND) {
            stopRefresh();
            log.debug("Mayak monitor deactivated, refresh stopped");
        }
    }

}
