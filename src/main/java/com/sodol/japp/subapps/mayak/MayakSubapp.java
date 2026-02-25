package com.sodol.japp.subapps.mayak;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.generic.McpProxySettingsCfg;
import com.sodol.dscw.mcp.generic.McpServerProxy;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.McpServerCfgUI;
import com.sodol.japp.ui.ToolbarButton;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

import com.sodol.japp.core.*;


/**
 * MayakSubapp - MCP Proxy Server.
 *
 * Runs McpServerProxy inside DSBaseApp. Backends register with this proxy
 * and clients connect via the external URL (e.g., https://sodol.org).
 *
 * Features:
 * - Accepts backend registrations at /_register endpoint
 * - Forwards tool calls to registered backends
 * - OAuth 2.1 authentication for clients (always enabled)
 * - Health checking of registered backends
 * - Persistent registration storage
 *
 * Configuration via Options page:
 * - Port, external URL, registration secret
 * - OAuth client credentials
 * - Auto-start option
 */
public class MayakSubapp extends Subapp implements DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    @DS_ORM
    protected McpProxySettingsCfg mayakProxySettingsCfg = new McpProxySettingsCfg();

    @DS_ORM
    protected boolean autoStart = false;

    // State
    private McpServerProxy server;
    private MayakMonitorFrame monitorFrame;
    private ToolbarButton toolbarButton;

    public MayakSubapp(App app) {
        super(app);
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void initSubapp() {

        this.loadCfg();

        this.server = new McpServerProxy(mayakProxySettingsCfg, "mayak", "1.0", "",
            app.getConfigDirectory(), "mayak_proxy_registrations.json", "mayak_oauth_tokens.json");

        // Create monitor frame (hidden in staging)
        createMonitorFrame();

        // Create toolbar button
        createToolbarButton();

        // Auto-start proxy if configured
        if (autoStart) {
            startServer();
        }

        log.debug("MayakSubapp initialized");
    }

    private void createToolbarButton() {
        toolbarButton = app.getToolbar().getSubappsSection().addButton(
                "M",
                "Mayak Monitor",
                this::showMonitor
        );
        log.debug("Added Mayak button to toolbar");
    }

    /**
     * Show and activate the monitor frame.
     */
    public void showMonitor() {
        if (monitorFrame != null) {
            app.showAndActivateFrame(monitorFrame);
        }
    }

    @Override
    public void stopSubapp() {
        stopServer();

        if (monitorFrame != null && !monitorFrame.isDisposed()) {
            this.getApp().removeFrame(monitorFrame);
            monitorFrame = null;
        }

        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            app.getToolbar().requestLayout();
        }

        log.debug("MayakSubapp stopped");
    }

    // =========================================================================
    // Monitor Frame
    // =========================================================================

    private void createMonitorFrame() {

        monitorFrame = new MayakMonitorFrame(this);

        //log.debug("Created Mayak monitor frame (hidden in staging)");

    }

    // =========================================================================
    // Proxy Lifecycle
    // =========================================================================

    public void startServer() {
        if (server.isRunning()) {
            log.debug("Mayak proxy already running");
            return;
        }

        try {

            // Create thread factory for DSThread tracking
            AtomicInteger counter = new AtomicInteger(1);
            ThreadFactory tf = r -> new DSThread(this, r, "Mayak-" + counter.getAndIncrement());

            server = new McpServerProxy(
                mayakProxySettingsCfg,
                "Mayak",
                this.getApp().getBuildNumber(),
                null,  // No instructions
                this.getApp().getConfigDirectory(),
                "mayak_proxy_registrations.json",
                "mayak_oauth_tokens.json",
                tf
            );

            server.start();

            if (monitorFrame != null && !monitorFrame.isDisposed()) {
                monitorFrame.updateStatus();
            }

            log.info("Mayak proxy started on port {}", mayakProxySettingsCfg.getMcpPort());

        } catch (Exception e) {
            log.error("Failed to start Mayak proxy: {}", e.getMessage(), e);
        }
    }

    public void stopServer() {
        if (server != null) {
            server.stop();
            //server = null;

            if (monitorFrame != null && !monitorFrame.isDisposed()) {
                monitorFrame.updateStatus();
            }

            log.info("Mayak proxy stopped");
        }
    }

    public McpServerProxy getServer() {
        return server;
    }

    @Override
    public int getCleanupAgeDays() {
        return 0;
    }

    @Override
    public boolean canCreateNew() {
        return true;
    }

    @Override
    public String getMenuLabel() {
        return "Mayak Monitor";
    }

    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        return new McpServerCfgUI(parent, mayakProxySettingsCfg, server.isRunning(), autoStart,
                this::startServer, this::stopServer);
    }

    public McpProxySettingsCfg getMayakProxySettingsCfg() {
        return mayakProxySettingsCfg;
    }

    public void setMayakProxySettingsCfg(McpProxySettingsCfg mayakProxySettingsCfg) {
        this.mayakProxySettingsCfg = mayakProxySettingsCfg;
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        McpServerCfgUI mcpServerCfgUI = (McpServerCfgUI)cfgUI;
        this.autoStart = mcpServerCfgUI.isAutoStart();
        boolean shouldRestart = server.isRunning();
        stopServer();
        super.onOptionsDlgApply(cfgUI);
        this.saveCfg();
        if (shouldRestart) {
            startServer();
        }
    }

    public boolean isAutoStart() {
        return autoStart;
    }

    public void setAutoStart(boolean autoStart) {
        this.autoStart = autoStart;
    }
}
