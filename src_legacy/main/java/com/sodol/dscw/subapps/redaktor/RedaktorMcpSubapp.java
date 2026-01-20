package com.sodol.dscw.subapps.redaktor;

import com.sodol.dscw.*;
import com.sodol.dscw.mcp.tools.FileTool;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.settings2.SettingsCopier;
import com.sodol.dscw.ui.HttpExchange;
import com.sodol.infra.SandboxRegistryVirtual;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowData;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * RedaktorMCP with UI integration.
 * <p>
 * Extends RedaktorMCP (which extends McpServerBackend) with:
 * <ul>
 *   <li>Monitor frame for viewing request/response activity</li>
 *   <li>Options page for configuration</li>
 *   <li>Subapp lifecycle integration</li>
 * </ul>
 *
 * @see RedaktorMCP
 */
public class RedaktorMcpSubapp extends RedaktorMCP implements Subapp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final FrameId MONITOR_FRAME_ID = FrameId.of(RedaktorMcpSubapp.class, RedaktorMcpMonitorFrame.class, "monitor");

    protected final App app;

    @Override
    public App getApp() {
        return app;
    }

    private RedaktorMcpMonitorFrame monitorFrame;

    // Settings (same object as getSettings(), cast for Redaktor-specific access)
    private final RedaktorMcpSubappSettings subappSettings;

    public RedaktorMcpSubapp(App app) throws IOException {
        super(AppSettings2.load(new RedaktorMcpSubappSettings()), app.getBuildNumber());
        this.app = app;
        this.subappSettings = (RedaktorMcpSubappSettings) getSettings();
    }

    // =========================================================================
    // Subapp Lifecycle
    // =========================================================================

    @Override
    public void initSubapp() {
        // Settings already loaded in constructor and passed to parent

        createMonitorFrame();
        // Set up DSThread factory for thread tracking
        AtomicInteger counter = new AtomicInteger(1);
        ThreadFactory tf = r -> new DSThread(monitorFrame, r, "Redaktor-" + counter.getAndIncrement());
        setThreadFactory(tf);
        initStatusBar();

        if (subappSettings.isAutoStart()) {
            try {
                start();
                if (monitorFrame != null && !monitorFrame.isDisposed()) {
                    monitorFrame.updateServerStatus();
                }
                updateStatusBar();
            } catch (IOException e) {
                log.error("Failed to auto-start Redaktor server: {}", e.getMessage(), e);
                addExchange(HttpExchange.error("Failed to start server: " + e.getMessage()));
            }
        }

        log.debug("RedaktorMcpSubapp initialized");
    }

    @Override
    protected void initSandboxRegistry() {
        sandboxRegistry = new SandboxRegistryVirtual();

        // Use getSettings() since this is called during super() before subappSettings field is set
        if (getSettings() instanceof RedaktorMcpSubappSettings settings) {
            for (RedaktorFileRootRow root : settings.getFileRoots().getRows()) {
                try {
                    sandboxRegistry.addRoot(root.getAlias(), Paths.get(root.getPath()));
                } catch (Exception e) {
                    log.warn("Failed to add root {}: {}", root.getAlias(), e.getMessage());
                }
            }
            log.info("Initialized sandbox registry with {} roots", settings.getFileRoots().getRows().size());
        } else {
            log.info("Initialized empty sandbox registry");
        }
    }

    @Override
    public void stopSubapp() {
        super.stop();

        if (monitorFrame != null && !monitorFrame.isDisposed()) {
            monitorFrame.updateServerStatus();
            this.getApp().getFrameManager().removeFrame(monitorFrame);
            monitorFrame = null;
        }

        disposeStatusBar();

        exchangeHistory.clear();
        log.debug("Stopped RedaktorMcpSubapp");
    }

    // =========================================================================
    // Exchange Logging (UI updates)
    // =========================================================================

    @Override
    protected void addExchange(HttpExchange exchange) {
        super.addExchange(exchange);

        Display.getDefault().asyncExec(() -> {
            if (isMonitorVisible() && monitorFrame != null && !monitorFrame.isDisposed()) {
                monitorFrame.addExchange(exchange);
            }
        });

        flashActivity();
    }

    // =========================================================================
    // Status Bar - Own Section
    // =========================================================================

    private Composite statusSection;
    private Label statusIcon;
    private Label statusText;
    private Color flashColor;

    // File activity section
    private Composite fileActivitySection;
    private Label fileActivityLabel;
    private String fullFilePath;  // Store for resize recalculation
    private int clearTimerId = 0;  // Track scheduled timer (incremented to invalidate old timers)
    private Color placeholderColor;  // Grey for idle text

    private void initStatusBar() {
        DSBaseAppStatusBar bar = this.getApp().getStatusBar();
        if (bar == null || bar.isDisposed()) return;

        // Create own section in the status bar
        statusSection = new Composite(bar, SWT.NONE);
        RowLayout layout = new RowLayout(SWT.HORIZONTAL);
        layout.marginTop = 0;
        layout.marginBottom = 0;
        layout.marginLeft = 4;
        layout.marginRight = 4;
        layout.spacing = 4;
        layout.center = true;
        statusSection.setLayout(layout);

        statusIcon = new Label(statusSection, SWT.NONE);
        statusText = new Label(statusSection, SWT.NONE);

        // Position at the start (leftmost)
        statusSection.moveAbove(null);

        flashColor = new Color(0, 200, 0);  // Bright green

        createFileActivitySection(bar);

        bar.layout(true);
    }

    private void createFileActivitySection(DSBaseAppStatusBar bar) {
        // EXACTLY like statusSection
        fileActivitySection = new Composite(bar, SWT.NONE);
        RowLayout layout = new RowLayout(SWT.HORIZONTAL);
        layout.marginTop = 0;
        layout.marginBottom = 0;
        layout.marginLeft = 4;
        layout.marginRight = 4;
        layout.spacing = 4;
        layout.center = true;
        fileActivitySection.setLayout(layout);

        fileActivityLabel = new Label(fileActivitySection, SWT.NONE);
        // No setLayoutData - exactly like statusIcon/statusText

        placeholderColor = new Color(0, 0, 0);  // Black for visibility
        showPlaceholder();

        // Recalculate on resize
        fileActivitySection.addListener(SWT.Resize, e -> updateDisplayedPath());

        // Position at the start (leftmost)
        fileActivitySection.moveAbove(null);

    }

    private void showPlaceholder() {
        if (fileActivityLabel != null && !fileActivityLabel.isDisposed()) {
            fileActivityLabel.setText("THIS IS PLACEHOLDER");
            fileActivityLabel.setForeground(placeholderColor);
            fileActivitySection.layout(true);
        }
    }

    private void disposeStatusBar() {
        if (flashColor != null && !flashColor.isDisposed()) {
            flashColor.dispose();
            flashColor = null;
        }
        if (placeholderColor != null && !placeholderColor.isDisposed()) {
            placeholderColor.dispose();
            placeholderColor = null;
        }
        if (fileActivitySection != null && !fileActivitySection.isDisposed()) {
            fileActivitySection.dispose();
            fileActivitySection = null;
            fileActivityLabel = null;
            fullFilePath = null;
        }
        if (statusSection != null && !statusSection.isDisposed()) {
            statusSection.dispose();
            statusSection = null;
            statusIcon = null;
            statusText = null;
        }
        DSBaseAppStatusBar bar = this.getApp().getStatusBar();
        if (bar != null && !bar.isDisposed()) {
            bar.layout(true);
        }
    }

    @Override
    protected void onRegistrationChanged() {
        Display.getDefault().asyncExec(this::updateStatusBar);
    }

    private void updateStatusBar() {
        if (statusIcon == null || statusIcon.isDisposed()) return;

        String icon, text;
        if (!isRunning()) {
            icon = "○";
            text = "Redaktor: Stopped";
        } else if (isStandaloneMode()) {
            icon = "●";
            text = "Redaktor: Port " + getSettings().getMcpPort();
        } else {
            switch (getRegistrationStatus()) {
                case CONNECTING -> { icon = "◐"; text = "Redaktor: connecting to Mayak..."; }
                case CONNECTED -> { icon = "●"; text = "Redaktor: connected to Mayak"; }
                case FAILED -> { icon = "●"; text = "Redaktor: not connected to Mayak"; }
                default -> { icon = "●"; text = "Redaktor: Running"; }
            }
        }
        statusIcon.setText(icon);
        statusText.setText(text);
        statusSection.layout(true);
    }

    private void flashActivity() {
        Display.getDefault().asyncExec(() -> {
            if (statusIcon == null || statusIcon.isDisposed()) return;
            if (flashColor == null) return;

            statusIcon.setForeground(flashColor);

            Display.getDefault().timerExec(200, () -> {
                if (statusIcon != null && !statusIcon.isDisposed()) {
                    statusIcon.setForeground(null);  // Reset to default
                }
            });
        });
    }

    // =========================================================================
    // Tool Execution Listener
    // =========================================================================

    @Override
    protected void onToolExecuted(McpTool tool) {
        if (!(tool instanceof FileTool fileTool)) return;

        List<String> paths = fileTool.getAffectedPaths();
        log.info("tool executed: {} {}", tool.getToolName(), paths);
        if (paths == null || paths.isEmpty()) return;

        // Show last path (destination for copy/move)
        String path = paths.get(paths.size() - 1);

        Display.getDefault().asyncExec(() -> {
            if (fileActivityLabel != null && !fileActivityLabel.isDisposed()) {
                setFilePath(path);
            }
        });
    }

    private void setFilePath(String path) {
        this.fullFilePath = path;
        updateDisplayedPath();
        resetClearTimer();
    }

    private void updateDisplayedPath() {
        if (fileActivityLabel == null || fileActivityLabel.isDisposed()) return;
        if (fullFilePath == null || fullFilePath.isEmpty()) {
            showPlaceholder();
            return;
        }

        int availableWidth = fileActivitySection.getBounds().width - 16;
        if (availableWidth <= 0) {
            fileActivityLabel.setText(fullFilePath);
            fileActivityLabel.setForeground(null);
            return;
        }

        GC gc = new GC(fileActivityLabel);
        String display = fullFilePath;

        // Truncate from LEFT with ellipsis prefix
        while (gc.textExtent(display).x > availableWidth && display.length() > 10) {
            if (display.startsWith("...")) {
                display = "..." + display.substring(4);
            } else {
                display = "..." + display.substring(1);
            }
        }
        gc.dispose();

        fileActivityLabel.setText(display);
        fileActivityLabel.setForeground(null);  // Default color (not grey)
        fileActivitySection.layout(true);
    }

    private void resetClearTimer() {
        // Increment timer ID to invalidate any previously scheduled timers
        clearTimerId++;
        final int myTimerId = clearTimerId;

        // Schedule 30-second clear
        Display.getDefault().timerExec(30_000, () -> {
            if (myTimerId != clearTimerId) return;  // Superseded by newer timer
            if (fileActivityLabel != null && !fileActivityLabel.isDisposed()) {
                fullFilePath = null;
                showPlaceholder();
            }
        });
    }

    // =========================================================================
    // Monitor Frame
    // =========================================================================

    private void createMonitorFrame() {
        FrameManager fm = this.getApp().getFrameManager();

        monitorFrame = new RedaktorMcpMonitorFrame(this);
        fm.register(monitorFrame);

        log.debug("Created Redaktor monitor frame (hidden in staging)");
    }

    public boolean isMonitorVisible() {
        if (monitorFrame == null || monitorFrame.isDisposed()) {
            return false;
        }
        FrameManager fm = this.getApp().getFrameManager();
        PanelName location = fm.getLocation(monitorFrame.getId());
        return location != null;
    }

    // =========================================================================
    // Subapp Interface
    // =========================================================================

    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        if (MONITOR_FRAME_ID.equals(frameId)) {
            if (monitorFrame == null || monitorFrame.isDisposed()) {
                createMonitorFrame();
            }
            return monitorFrame;
        }
        return null;
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        if (MONITOR_FRAME_ID.equals(frameId)) {
            return (monitorFrame != null && !monitorFrame.isDisposed()) ? monitorFrame : null;
        }
        return null;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame == monitorFrame) {
            log.debug("Redaktor monitor frame hidden");
        }
    }

    @Override
    public int getCleanupAgeDays() {
        return 0;
    }

    @Override
    public boolean canCreateNew() {
        return false;
    }

    @Override
    public String getMenuLabel() {
        return null;
    }

    // =========================================================================
    // Settings
    // =========================================================================

    public RedaktorMcpSubappSettings getSubappSettings() {
        return subappSettings;
    }

    @Override
    public void saveSubapp() {
        if (subappSettings != null) {
            AppSettings2.save(subappSettings);
        }
    }

    // =========================================================================
    // Options Page
    // =========================================================================

    @Override
    public DS_Settings getOptionsSettings() {
        return subappSettings;
    }

    @Override
    public void updateSettings(DS_Settings workCopy) {
        if (workCopy instanceof RedaktorMcpSubappSettings incoming) {
            SettingsCopier.copy(subappSettings, incoming);
            AppSettings2.save(subappSettings);
            reloadSandboxRegistry();  // Apply file roots changes
            log.debug("RedaktorMcpSubapp settings updated from dialog");
        }
    }

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        RedaktorMcpSubappSettings settings = (RedaktorMcpSubappSettings) workCopy;
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(2, false));

        // Auto-start checkbox
        Button autoStartCheck = new Button(page, SWT.CHECK);
        autoStartCheck.setText("Auto-start server when application starts");
        GridData autoStartData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        autoStartData.horizontalSpan = 2;
        autoStartCheck.setLayoutData(autoStartData);
        autoStartCheck.setSelection(settings.isAutoStart());
        autoStartCheck.addListener(SWT.Selection, e -> settings.setAutoStart(autoStartCheck.getSelection()));

        // Port
        Label portLabel = new Label(page, SWT.NONE);
        portLabel.setText("Port:");
        Text portText = new Text(page, SWT.BORDER);
        portText.setLayoutData(new GridData(100, SWT.DEFAULT));
        portText.setText(String.valueOf(settings.getMcpPort()));
        portText.addListener(SWT.Modify, e -> {
            try { settings.setMcpPort(Integer.parseInt(portText.getText().trim())); }
            catch (NumberFormatException ignored) {}
        });

        // Separator
        Label sep = new Label(page, SWT.SEPARATOR | SWT.HORIZONTAL);
        GridData sepData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        sepData.horizontalSpan = 2;
        sep.setLayoutData(sepData);

        // File roots section
        Label rootsHeader = new Label(page, SWT.NONE);
        rootsHeader.setText("File Roots (sandboxed directories):");
        GridData headerData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        headerData.horizontalSpan = 2;
        rootsHeader.setLayoutData(headerData);

        // Table for roots
        Table rootsTable = new Table(page, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        rootsTable.setHeaderVisible(true);
        rootsTable.setLinesVisible(true);
        GridData tableData = new GridData(SWT.FILL, SWT.FILL, true, true);
        tableData.horizontalSpan = 2;
        tableData.heightHint = 150;
        rootsTable.setLayoutData(tableData);

        TableColumn aliasCol = new TableColumn(rootsTable, SWT.NONE);
        aliasCol.setText("Alias");
        aliasCol.setWidth(100);

        TableColumn pathCol = new TableColumn(rootsTable, SWT.NONE);
        pathCol.setText("Path");
        pathCol.setWidth(350);

        // Load existing roots into table from work copy
        for (RedaktorFileRootRow root : settings.getFileRoots().getRows()) {
            TableItem item = new TableItem(rootsTable, SWT.NONE);
            item.setText(0, root.getAlias());
            item.setText(1, root.getPath());
        }

        // Buttons
        Composite buttonRow = new Composite(page, SWT.NONE);
        buttonRow.setLayout(new GridLayout(2, false));
        GridData buttonData = new GridData(SWT.LEFT, SWT.TOP, false, false);
        buttonData.horizontalSpan = 2;
        buttonRow.setLayoutData(buttonData);

        Button addButton = new Button(buttonRow, SWT.PUSH);
        addButton.setText("Add...");
        addButton.addListener(SWT.Selection, e -> {
            DirectoryDialog dialog = new DirectoryDialog(page.getShell());
            dialog.setText("Select File Root Directory");
            String selectedPath = dialog.open();
            if (selectedPath != null) {
                String alias = Path.of(selectedPath).getFileName().toString();

                // Check for duplicates in work copy
                if (settings.getFileRoots().containsAlias(alias)) {
                    MessageBox mb = new MessageBox(page.getShell(), SWT.ICON_WARNING | SWT.OK);
                    mb.setText("Duplicate Alias");
                    mb.setMessage("A root with alias '" + alias + "' already exists.");
                    mb.open();
                    return;
                }

                // Add to work copy and table
                settings.getFileRoots().add(new RedaktorFileRootRow(alias, selectedPath));
                TableItem item = new TableItem(rootsTable, SWT.NONE);
                item.setText(0, alias);
                item.setText(1, selectedPath);
            }
        });

        Button removeButton = new Button(buttonRow, SWT.PUSH);
        removeButton.setText("Remove");
        removeButton.addListener(SWT.Selection, e -> {
            int idx = rootsTable.getSelectionIndex();
            if (idx >= 0) {
                String alias = rootsTable.getItem(idx).getText(0);
                settings.getFileRoots().remove(alias);  // Remove from work copy
                rootsTable.remove(idx);
            }
        });

        // Note
        Label note = new Label(page, SWT.WRAP);
        note.setText("File roots define sandboxed directories that MCP clients can access. " +
            "Clients see virtual paths like /alias/path and cannot escape these directories.");
        GridData noteData = new GridData(SWT.FILL, SWT.BOTTOM, true, false);
        noteData.horizontalSpan = 2;
        noteData.widthHint = 400;
        note.setLayoutData(noteData);

        // Separator for Mayak section
        Label sep2 = new Label(page, SWT.SEPARATOR | SWT.HORIZONTAL);
        GridData sep2Data = new GridData(SWT.FILL, SWT.CENTER, true, false);
        sep2Data.horizontalSpan = 2;
        sep2.setLayoutData(sep2Data);

        // Mayak section header
        Label mayakHeader = new Label(page, SWT.NONE);
        mayakHeader.setText("Mayak Proxy Registration");
        mayakHeader.setFont(this.getApp().getAppFont());
        GridData mayakHeaderData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        mayakHeaderData.horizontalSpan = 2;
        mayakHeader.setLayoutData(mayakHeaderData);

        // Mayak enabled checkbox (inverted: checked = NOT standalone mode)
        Button mayakCheck = new Button(page, SWT.CHECK);
        mayakCheck.setText("Register with Mayak proxy on startup");
        GridData mayakCheckData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        mayakCheckData.horizontalSpan = 2;
        mayakCheck.setLayoutData(mayakCheckData);
        mayakCheck.setSelection(!settings.isStandaloneMode());
        mayakCheck.addListener(SWT.Selection, e -> settings.setStandaloneMode(!mayakCheck.getSelection()));

        // Proxy URL
        Label mayakUrlLabel = new Label(page, SWT.NONE);
        mayakUrlLabel.setText("Proxy URL:");
        Text mayakUrlText = new Text(page, SWT.BORDER);
        mayakUrlText.setLayoutData(new GridData(250, SWT.DEFAULT));
        mayakUrlText.setText(settings.getProxyUrl());
        mayakUrlText.addListener(SWT.Modify, e -> settings.setProxyUrl(mayakUrlText.getText().trim()));

        // Backend Name
        Label mayakNameLabel = new Label(page, SWT.NONE);
        mayakNameLabel.setText("Server Name:");
        Text mayakNameText = new Text(page, SWT.BORDER);
        mayakNameText.setLayoutData(new GridData(150, SWT.DEFAULT));
        mayakNameText.setText(settings.getBackendName());
        mayakNameText.addListener(SWT.Modify, e -> settings.setBackendName(mayakNameText.getText().trim()));

        // Proxy Secret
        Label mayakSecretLabel = new Label(page, SWT.NONE);
        mayakSecretLabel.setText("Registration Secret:");
        Composite mayakSecretRow = new Composite(page, SWT.NONE);
        mayakSecretRow.setLayout(new RowLayout(SWT.HORIZONTAL));
        Text mayakSecretText = new Text(mayakSecretRow, SWT.BORDER);
        mayakSecretText.setLayoutData(new RowData(200, SWT.DEFAULT));
        mayakSecretText.setText(settings.getProxySecret());
        mayakSecretText.addListener(SWT.Modify, e -> settings.setProxySecret(mayakSecretText.getText()));
        Button mayakSecretToggle = new Button(mayakSecretRow, SWT.PUSH);
        mayakSecretToggle.setText("Hide");
        mayakSecretToggle.addListener(SWT.Selection, e -> {
            if (mayakSecretText.getEchoChar() == '\0') {
                mayakSecretText.setEchoChar('●');
                mayakSecretToggle.setText("Show");
            } else {
                mayakSecretText.setEchoChar('\0');
                mayakSecretToggle.setText("Hide");
            }
        });

        return page;
    }
}
