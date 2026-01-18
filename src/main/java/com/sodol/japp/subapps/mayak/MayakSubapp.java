package com.sodol.japp.subapps.mayak;

import com.sodol.dscw.mcp.generic.McpProxySettingsCfg;
import com.sodol.dscw.mcp.generic.McpServerProxy;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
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
public class MayakSubapp implements Subapp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Shared settings ID for subapp-wide configuration. */
    private static final String SHARED_ID = "MayakSubapp:shared";

    protected final App app;

    @Override
    public App getApp() {
        return app;
    }

    // Defaults
    public static final int PORT_DEFAULT = 8080;
    public static final String EXTERNAL_URL_DEFAULT = "https://sodol.org";
    public static final String CLIENT_ID_DEFAULT = "ds";
    public static final String CLIENT_SECRET_DEFAULT = "sdfhgdgfhdf";
    public static final boolean AUTO_START_DEFAULT = false;

    // State
    private McpServerProxy proxy;
    private MayakMonitorFrame monitorFrame;

    // Settings
    private MayakSubappSettings subappSettings;

    public MayakSubapp(App app) {
        this.app = app;
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void initSubapp() {
        subappSettings = new MayakSubappSettings();

        // Create monitor frame (hidden in staging)
        createMonitorFrame();

        // Auto-start proxy if configured
        if (shouldAutoStart()) {
            startProxy();
        }

        log.debug("MayakSubapp initialized");
    }

    @Override
    public void stopSubapp() {
        stopProxy();

        if (monitorFrame != null && !monitorFrame.isDisposed()) {
            this.getApp().removeFrame(monitorFrame);
            monitorFrame = null;
        }

        log.debug("MayakSubapp stopped");
    }

    // =========================================================================
    // Monitor Frame
    // =========================================================================

    private void createMonitorFrame() {
/*
        FrameManager fm = this.getApp().getFrameManager();

        monitorFrame = new MayakMonitorFrame(this);
        fm.register(monitorFrame);

        log.debug("Created Mayak monitor frame (hidden in staging)");
*/
    }

    // =========================================================================
    // Proxy Lifecycle
    // =========================================================================

    public void startProxy() {
        if (isProxyRunning()) {
            log.debug("Mayak proxy already running");
            return;
        }

        try {
            MayakProxySettingsCfg settings = new MayakProxySettingsCfg();

            // Create thread factory for DSThread tracking
            AtomicInteger counter = new AtomicInteger(1);
            ThreadFactory tf = r -> new DSThread(monitorFrame, r, "Mayak-" + counter.getAndIncrement());

            proxy = new McpServerProxy(
                settings,
                "Mayak",
                this.getApp().getBuildNumber(),
                null,  // No instructions
                this.getApp().getWorkingDirectory(),
                tf
            );

            proxy.start();

            if (monitorFrame != null && !monitorFrame.isDisposed()) {
                monitorFrame.updateStatus();
            }

            log.info("Mayak proxy started on port {}", settings.getMcpPort());

        } catch (Exception e) {
            log.error("Failed to start Mayak proxy: {}", e.getMessage(), e);
        }
    }

    public void stopProxy() {
        if (proxy != null) {
            proxy.stop();
            proxy = null;

            if (monitorFrame != null && !monitorFrame.isDisposed()) {
                monitorFrame.updateStatus();
            }

            log.info("Mayak proxy stopped");
        }
    }

    public boolean isProxyRunning() {
        return proxy != null;
    }

    public McpServerProxy getProxy() {
        return proxy;
    }

    // =========================================================================
    // Settings Accessors
    // =========================================================================

    public int getPort() {
        return subappSettings != null ? subappSettings.getPort() : PORT_DEFAULT;
    }

    public String getExternalUrl() {
        return subappSettings != null ? subappSettings.getExternalUrl() : EXTERNAL_URL_DEFAULT;
    }

    public String getRegistrationSecret() {
        return subappSettings != null ? subappSettings.getRegistrationSecret() : Globals.MAYAK_SECRET_DEFAULT;
    }

    public String getClientId() {
        return subappSettings != null ? subappSettings.getClientId() : CLIENT_ID_DEFAULT;
    }

    public String getClientSecret() {
        return subappSettings != null ? subappSettings.getClientSecret() : CLIENT_SECRET_DEFAULT;
    }

    public boolean shouldAutoStart() {
        return subappSettings != null ? subappSettings.isAutoStart() : AUTO_START_DEFAULT;
    }

    // =========================================================================
    // Subapp Interface
    // =========================================================================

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

    // =========================================================================
    // Settings
    // =========================================================================

    public MayakSubappSettings getSubappSettings() {
        return subappSettings;
    }

    @Override
    public void saveSubapp() {
    }

    // =========================================================================
    // Options Page
    // =========================================================================

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, String persistenceSuffix) {
        return null;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {

    }


    // =========================================================================
    // Settings Class
    // =========================================================================

    private class MayakProxySettingsCfg extends McpProxySettingsCfg {
        @Override
        public int getMcpPort() {
            return getPort();
        }

        @Override
        public String getRegistrationSecret() {
            return MayakSubapp.this.getRegistrationSecret();
        }

        @Override
        public String getExternalUrl() {
            return MayakSubapp.this.getExternalUrl();
        }

        @Override
        public boolean isAuthEnabled() {
            return true;  // OAuth always enabled
        }

        @Override
        public String getAuthClientId() {
            return getClientId();
        }

        @Override
        public String getAuthClientSecret() {
            return MayakSubapp.this.getClientSecret();
        }
    }
}
