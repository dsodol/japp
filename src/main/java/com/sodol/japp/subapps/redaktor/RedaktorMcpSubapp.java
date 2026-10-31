package com.sodol.japp.subapps.redaktor;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.generic.McpBackendSettingsCfg;
import com.sodol.dscw.mcp.generic.McpSettingsCfg;
import com.sodol.dscw.mcp.tools.FileTool;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.japp.core.*;
import com.sodol.infra.SandboxRegistry;
import com.sodol.infra.SandboxRegistryRealPaths;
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
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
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
public class RedaktorMcpSubapp extends Subapp implements DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    @DS_ORM
    protected McpBackendSettingsCfg mcpSettingsCfg = new McpBackendSettingsCfg();

    @DS_ORM
    protected boolean autoStart = false;

    protected RedaktorMCP server;

    @DS_ORM(elementClass = RedaktorFileRootRowCfg.class)
    protected Map<String, RedaktorFileRootRowCfg> fileRoots = new TreeMap<>();

    @DS_ORM
    protected RedaktorPathsCfg pathsCfg = new RedaktorPathsCfg();

    /** Why the current roots/path settings are unusable; null when they are fine. The server will not start while set. */
    protected String configError;

    private RedaktorMcpMonitorFrame monitorFrame;

    public RedaktorMcpSubapp(App app) throws IOException {
        super(app);
        mcpSettingsCfg.setBackendName("redaktor");
        mcpSettingsCfg.setMcpPort(8081);
    }

    // =========================================================================
    // Subapp Lifecycle
    // =========================================================================

    @Override
    public void initSubapp() {

        this.loadCfg();
        createServer();

        createMonitorFrame();

        //initStatusBar();

        if (autoStart) {
            startService();
        }

        log.debug("RedaktorMcpSubapp initialized");
    }

    /**
     * Build a new server from the current settings. Tools keep the registry they were
     * registered with, so any change to roots, path mode or server settings needs a new server.
     * Settings that cannot be used leave an empty registry and {@link #configError} set,
     * and {@link #startService()} refuses to start.
     */
    protected void createServer() {
        SandboxRegistry registry;
        try {
            registry = buildRegistry();
            configError = null;
        } catch (IllegalArgumentException e) {
            configError = e.getMessage();
            log.error("Redaktor file roots unusable: {}", configError);
            registry = new SandboxRegistryVirtual();  // empty: every path is refused
        }

        server = new RedaktorMCP(mcpSettingsCfg, "1.01", registry);

        // DSThread factory for thread tracking
        AtomicInteger counter = new AtomicInteger(1);
        ThreadFactory tf = r -> new DSThread(this, r, "Redaktor-" + counter.getAndIncrement());
        server.setThreadFactory(tf);

        // Tools other subapps add to every agent session, as HR does
        for (McpToolContributor contributor : app.findSubapps(McpToolContributor.class)) {
            contributor.registerMcpTools(server.getToolContext(), registry, "redaktor");
        }
    }

    /**
     * Registry for the configured path mode and file roots.
     *
     * @throws IllegalArgumentException with a readable message when the settings cannot be used
     */
    protected SandboxRegistry buildRegistry() {
        if (pathsCfg.getPathMode() == RedaktorPathsCfg.PathMode.REAL) {
            // As an HR session: the default root (if any) first, then the other roots.
            // No default root: absolute paths only.
            String defaultAlias = pathsCfg.getDefaultRoot();
            RedaktorFileRootRowCfg defaultRow = defaultAlias.isEmpty() ? null : fileRoots.get(defaultAlias);
            if (!defaultAlias.isEmpty() && defaultRow == null) {
                log.warn("Default root '{}' is not a file root; using none", defaultAlias);
            }
            List<String> roots = new ArrayList<>();
            if (defaultRow != null) {
                roots.add(defaultRow.getPath());
            }
            for (RedaktorFileRootRowCfg row : fileRoots.values()) {
                if (!roots.contains(row.getPath())) {
                    roots.add(row.getPath());
                }
            }
            String currentDirectory = defaultRow == null ? null : defaultRow.getPath();
            return new SandboxRegistryRealPaths(currentDirectory, roots.toArray(String[]::new));
        }

        SandboxRegistryVirtual registry = new SandboxRegistryVirtual();
        for (RedaktorFileRootRowCfg row : fileRoots.values()) {
            registry.addRoot(row.getAlias(), Path.of(row.getPath()));
        }
        return registry;
    }

    @Override
    public void stopSubapp() {
        stopService();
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

        monitorFrame = new RedaktorMcpMonitorFrame(this);
        //log.debug("Created Redaktor monitor frame (hidden in staging)");
    }

    public boolean isMonitorVisible() {

        if (monitorFrame == null || monitorFrame.isDisposed()) {
            return false;
        }
        PanelName location = app.getLocation(monitorFrame);
        return location != null;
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
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        FileRootsCfgUI fileRootsUI = new FileRootsCfgUI(parent, fileRoots);
        RedaktorPathsCfgUI pathsUI = new RedaktorPathsCfgUI(parent, pathsCfg, fileRootsUI);
        McpServerCfgUI serverUI = new McpServerCfgUI(parent, mcpSettingsCfg, server.isRunning(), autoStart,
                this::startService, this::stopService);
        return new RedaktorOptionsCfgUI(fileRootsUI, pathsUI, serverUI);
    }

    private static class RedaktorOptionsCfgUI extends CfgUI {
        final FileRootsCfgUI fileRootsUI;
        final RedaktorPathsCfgUI pathsUI;
        final McpServerCfgUI serverUI;

        RedaktorOptionsCfgUI(FileRootsCfgUI fileRootsUI, RedaktorPathsCfgUI pathsUI, McpServerCfgUI serverUI) {
            super(fileRootsUI, pathsUI, serverUI);
            this.fileRootsUI = fileRootsUI;
            this.pathsUI = pathsUI;
            this.serverUI = serverUI;
        }
    }

    public void startService() {
        if (configError != null) {
            log.error("Redaktor not started: {}", configError);
            return;
        }
        try {
            server.start();
        } catch (Exception e) {
            log.error("Cannot start", e);
        }
    }

    public void stopService() {
        server.stop();
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        RedaktorOptionsCfgUI optionsUI = (RedaktorOptionsCfgUI) cfgUI;
        this.autoStart = optionsUI.serverUI.isAutoStart();
        boolean shouldRestart = server.isRunning();
        stopService();

        cfgUI.apply();
        this.saveCfg();

        createServer();
        if (shouldRestart) {
            startService();
        }
    }

    public McpBackendSettingsCfg getMcpSettingsCfg() {
        return mcpSettingsCfg;
    }

    public boolean isAutoStart() {
        return autoStart;
    }

    public void setAutoStart(boolean autoStart) {
        this.autoStart = autoStart;
    }
}
