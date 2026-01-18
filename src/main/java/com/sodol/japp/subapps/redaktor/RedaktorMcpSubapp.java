package com.sodol.japp.subapps.redaktor;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.generic.McpBackendSettingsCfg;
import com.sodol.dscw.mcp.generic.McpSettingsCfg;
import com.sodol.dscw.mcp.tools.FileTool;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.japp.core.*;
import com.sodol.infra.SandboxRegistryVirtual;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.HttpLogPanel_HttpExchange;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.McpServerCfgUI;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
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
public class RedaktorMcpSubapp implements Subapp, DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final App app;

    @DS_ORM
    protected McpBackendSettingsCfg mcpSettingsCfg = new McpBackendSettingsCfg();

    @DS_ORM
    protected boolean autoStart = false;

    protected RedaktorMCP server;

    @DS_ORM(elementClass = RedaktorFileRootRowCfg.class)
    protected Map<String, RedaktorFileRootRowCfg> fileRoots = new TreeMap<>();

    @Override
    public App getApp() {
        return app;
    }

    private RedaktorMcpMonitorFrame monitorFrame;

    public RedaktorMcpSubapp(App app) throws IOException {
        //super(new RedaktorMcpSubappSettingsCfg(), app.getBuildNumber());
        this.app = app;
        mcpSettingsCfg.setBackendName("redaktor");
        mcpSettingsCfg.setMcpPort(8081);
    }

    // =========================================================================
    // Subapp Lifecycle
    // =========================================================================

    @Override
    public void initSubapp() {

        this.loadCfg();
        this.server = new RedaktorMCP(mcpSettingsCfg, "1.01");
        
        createMonitorFrame();
        // Set up DSThread factory for thread tracking
        AtomicInteger counter = new AtomicInteger(1);
        ThreadFactory tf = r -> new DSThread(this, r, "Redaktor-" + counter.getAndIncrement());
        //setThreadFactory(tf);
        //initStatusBar();

        if (autoStart) {
/*
            try {
                start();
                if (monitorFrame != null && !monitorFrame.isDisposed()) {
                    monitorFrame.updateServerStatus();
                }
                updateStatusBar();
            } catch (IOException e) {
                log.error("Failed to auto-start Redaktor server: {}", e.getMessage(), e);
                addExchange(HttpLogPanel_HttpExchange.error("Failed to start server: " + e.getMessage()));
            }
*/
        }

        log.debug("RedaktorMcpSubapp initialized");
    }

    protected void initSandboxRegistry() {
/*
        sandboxRegistry = new SandboxRegistryVirtual();

        // Use getSettings() since this is called during super() before subappSettings field is set
        if (getSettings() instanceof RedaktorMcpSubappSettingsCfg settings) {
            for (RedaktorFileRootRowCfg root : settings.getFileRoots().getRows()) {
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
*/
    }

    @Override
    public void stopSubapp() {
/*
        super.stop();

        if (monitorFrame != null && !monitorFrame.isDisposed()) {
            monitorFrame.updateServerStatus();
            //this.getApp().getFrameManager().removeFrame(monitorFrame);
            monitorFrame = null;
        }

        disposeStatusBar();

        exchangeHistory.clear();
        log.debug("Stopped RedaktorMcpSubapp");
*/
    }

    // =========================================================================
    // Exchange Logging (UI updates)
    // =========================================================================

    protected void addExchange(HttpLogPanel_HttpExchange exchange) {
/*
        super.addExchange(exchange);

        Display.getDefault().asyncExec(() -> {
            if (isMonitorVisible() && monitorFrame != null && !monitorFrame.isDisposed()) {
                monitorFrame.addExchange(exchange);
            }
        });

        flashActivity();
*/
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

/*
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
*/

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
/*
        DSBaseAppStatusBar bar = this.getApp().getStatusBar();
        if (bar != null && !bar.isDisposed()) {
            bar.layout(true);
        }
*/
    }

/*
    @Override
    protected void onRegistrationChanged() {
        Display.getDefault().asyncExec(this::updateStatusBar);
    }
*/

    private void updateStatusBar() {
/*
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
*/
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

/*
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
*/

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
/*
        FrameManager fm = this.getApp().getFrameManager();

        monitorFrame = new RedaktorMcpMonitorFrame(this);
        fm.register(monitorFrame);

        log.debug("Created Redaktor monitor frame (hidden in staging)");
*/
    }

    public boolean isMonitorVisible() {
/*
        if (monitorFrame == null || monitorFrame.isDisposed()) {
            return false;
        }
        FrameManager fm = this.getApp().getFrameManager();
        PanelName location = fm.getLocation(monitorFrame.getId());
        return location != null;
*/
        return false;
    }

    // =========================================================================
    // Subapp Interface
    // =========================================================================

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

    @Override
    public void saveSubapp() {
/*
        if (subappSettings != null) {
            AppSettings2.save(subappSettings);
        }
*/
    }

    // =========================================================================
    // Options Page
    // =========================================================================

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        return null;
    }

    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        FileRootsCfgUI fileRootsUI = new FileRootsCfgUI(parent, fileRoots);
        McpServerCfgUI serverUI = new McpServerCfgUI(parent, mcpSettingsCfg, server.isRunning(), autoStart,
                this::startService, this::stopService);
        return new RedaktorOptionsCfgUI(fileRootsUI, serverUI);
    }

    private static class RedaktorOptionsCfgUI extends CfgUI {
        final FileRootsCfgUI fileRootsUI;
        final McpServerCfgUI serverUI;

        RedaktorOptionsCfgUI(FileRootsCfgUI fileRootsUI, McpServerCfgUI serverUI) {
            super(fileRootsUI, serverUI);
            this.fileRootsUI = fileRootsUI;
            this.serverUI = serverUI;
        }
    }

    public void startService() {
    }

    public void stopService() {
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        RedaktorOptionsCfgUI optionsUI = (RedaktorOptionsCfgUI) cfgUI;
        this.autoStart = optionsUI.serverUI.isAutoStart();
        boolean shouldRestart = server.isRunning();
        stopService();
        Subapp.super.onOptionsDlgApply(cfgUI);
        this.saveCfg();
        if (shouldRestart) {
            startService();
        }
    }

}
