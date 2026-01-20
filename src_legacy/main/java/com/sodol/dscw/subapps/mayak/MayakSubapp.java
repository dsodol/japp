package com.sodol.dscw.subapps.mayak;

import com.sodol.dscw.*;
import com.sodol.dscw.mcp.generic.McpProxySettings;
import com.sodol.dscw.mcp.generic.McpServerProxy;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.settings2.SettingsCopier;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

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

    // Frame ID for singleton monitor
    private static final FrameId MONITOR_FRAME_ID = FrameId.of(MayakSubapp.class, MayakMonitorFrame.class, "singleton");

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
        subappSettings = AppSettings2.load(new MayakSubappSettings());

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
            this.getApp().getFrameManager().removeFrame(monitorFrame);
            monitorFrame = null;
        }

        log.debug("MayakSubapp stopped");
    }

    // =========================================================================
    // Monitor Frame
    // =========================================================================

    private void createMonitorFrame() {
        FrameManager fm = this.getApp().getFrameManager();

        monitorFrame = new MayakMonitorFrame(this);
        fm.register(monitorFrame);

        log.debug("Created Mayak monitor frame (hidden in staging)");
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
            MayakProxySettings settings = new MayakProxySettings();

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
        return subappSettings != null ? subappSettings.getRegistrationSecret() : this.getApp().MAYAK_SECRET_DEFAULT;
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
            log.debug("Mayak monitor frame hidden");
        }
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

    // =========================================================================
    // Settings
    // =========================================================================

    public MayakSubappSettings getSubappSettings() {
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
        if (workCopy instanceof MayakSubappSettings incoming) {
            SettingsCopier.copy(subappSettings, incoming);
            AppSettings2.save(subappSettings);
            log.debug("MayakSubapp settings updated from dialog");
        }
    }

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        MayakSubappSettings settings = (MayakSubappSettings) workCopy;
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(2, false));

        // ==================== Server Section ====================
        Label serverHeader = new Label(page, SWT.NONE);
        serverHeader.setText("Server");
        serverHeader.setFont(this.getApp().getAppFont());
        GridData serverHeaderData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        serverHeaderData.horizontalSpan = 2;
        serverHeader.setLayoutData(serverHeaderData);

        // Port
        Label portLabel = new Label(page, SWT.NONE);
        portLabel.setText("Port:");
        Text portText = new Text(page, SWT.BORDER);
        portText.setLayoutData(new GridData(100, SWT.DEFAULT));
        portText.setText(String.valueOf(settings.getPort()));
        portText.addListener(SWT.Modify, e -> {
            try { settings.setPort(Integer.parseInt(portText.getText().trim())); }
            catch (NumberFormatException ignored) {}
        });

        // External URL
        Label urlLabel = new Label(page, SWT.NONE);
        urlLabel.setText("External URL:");
        Text urlText = new Text(page, SWT.BORDER);
        urlText.setLayoutData(new GridData(250, SWT.DEFAULT));
        urlText.setText(settings.getExternalUrl());
        urlText.addListener(SWT.Modify, e -> settings.setExternalUrl(urlText.getText().trim()));

        // Auto-start checkbox
        Button autoStartCheck = new Button(page, SWT.CHECK);
        autoStartCheck.setText("Auto-start proxy on launch");
        GridData autoStartData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        autoStartData.horizontalSpan = 2;
        autoStartCheck.setLayoutData(autoStartData);
        autoStartCheck.setSelection(settings.isAutoStart());
        autoStartCheck.addListener(SWT.Selection, e -> settings.setAutoStart(autoStartCheck.getSelection()));

        // ==================== Registration Section ====================
        Label sep1 = new Label(page, SWT.SEPARATOR | SWT.HORIZONTAL);
        GridData sep1Data = new GridData(SWT.FILL, SWT.CENTER, true, false);
        sep1Data.horizontalSpan = 2;
        sep1.setLayoutData(sep1Data);

        Label regHeader = new Label(page, SWT.NONE);
        regHeader.setText("Registration");
        regHeader.setFont(this.getApp().getAppFont());
        GridData regHeaderData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        regHeaderData.horizontalSpan = 2;
        regHeader.setLayoutData(regHeaderData);

        // Registration secret
        Label secretLabel = new Label(page, SWT.NONE);
        secretLabel.setText("Secret:");
        Text secretText = new Text(page, SWT.BORDER);
        secretText.setLayoutData(new GridData(250, SWT.DEFAULT));
        secretText.setText(settings.getRegistrationSecret());
        secretText.addListener(SWT.Modify, e -> settings.setRegistrationSecret(secretText.getText()));

        // ==================== OAuth Section ====================
        Label sep2 = new Label(page, SWT.SEPARATOR | SWT.HORIZONTAL);
        GridData sep2Data = new GridData(SWT.FILL, SWT.CENTER, true, false);
        sep2Data.horizontalSpan = 2;
        sep2.setLayoutData(sep2Data);

        Label oauthHeader = new Label(page, SWT.NONE);
        oauthHeader.setText("OAuth");
        oauthHeader.setFont(this.getApp().getAppFont());
        GridData oauthHeaderData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        oauthHeaderData.horizontalSpan = 2;
        oauthHeader.setLayoutData(oauthHeaderData);

        // Client ID
        Label clientIdLabel = new Label(page, SWT.NONE);
        clientIdLabel.setText("Client ID:");
        Text clientIdText = new Text(page, SWT.BORDER);
        clientIdText.setLayoutData(new GridData(150, SWT.DEFAULT));
        clientIdText.setText(settings.getClientId());
        clientIdText.addListener(SWT.Modify, e -> settings.setClientId(clientIdText.getText().trim()));

        // Client Secret
        Label clientSecretLabel = new Label(page, SWT.NONE);
        clientSecretLabel.setText("Client Secret:");
        Text clientSecretText = new Text(page, SWT.BORDER);
        clientSecretText.setLayoutData(new GridData(200, SWT.DEFAULT));
        clientSecretText.setText(settings.getClientSecret());
        clientSecretText.addListener(SWT.Modify, e -> settings.setClientSecret(clientSecretText.getText()));

        return page;
    }

    // =========================================================================
    // Settings Class
    // =========================================================================

    private class MayakProxySettings extends McpProxySettings {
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
