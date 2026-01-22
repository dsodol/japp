package com.sodol.japp.subapps.versioner_control_center;

import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_No_UI_Gen;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.StartableStoppableServiceCfgUI;
import com.sodol.japp.versioner.client.ConnectionListener;
import com.sodol.japp.versioner.client.RetryPolicy;
import com.sodol.japp.versioner.client.VersionerClient;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Subapp for controlling and monitoring the Versioner sync server.
 * Connects to the server via HTTP and displays file roots.
 */
public class VersionerControlCenterSubapp extends Subapp implements DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Connection settings
    @DS_ORM
    protected String serverUrl = "http://192.168.1.55:8090";

    // Auto-connect flag (handled by custom UI)
    @DS_ORM
    @DS_No_UI_Gen
    protected boolean autoConnect = false;

    // Client with retry support
    protected VersionerClient client;

    // Monitor frame (singleton)
    private VersionerControlCenterFrame frame;

    public VersionerControlCenterSubapp(App app) {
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

        log.debug("VersionerControlCenterSubapp initialized");
    }

    @Override
    public void stopSubapp() {
        disconnectFromServer();
        log.debug("VersionerControlCenterSubapp stopped");
    }

    @Override
    public void saveSubapp() {
        this.saveCfg();
    }

    // =========================================================================
    // Connection Control
    // =========================================================================

    public void connectToServer() {
        if (client != null) {
            client.shutdown();
        }

        client = new VersionerClient(serverUrl, RetryPolicy.limited(5));
        client.setConnectionListener(new ConnectionListener() {
            @Override
            public void onConnecting(int attempt, int maxAttempts) {
                notifyFrame("onConnecting", attempt, maxAttempts);
            }

            @Override
            public void onConnected() {
                notifyFrame("onConnected", 0, 0);
            }

            @Override
            public void onDisconnected(String reason) {
                notifyFrame("onDisconnected", reason);
            }

            @Override
            public void onRetryScheduled(long delayMs) {
                notifyFrame("onRetryScheduled", delayMs);
            }
        });

        client.connect();
    }

    private void notifyFrame(String event, Object... args) {
        Display.getDefault().asyncExec(() -> {
            if (frame != null && !frame.isDisposed()) {
                switch (event) {
                    case "onConnecting" -> frame.onConnecting((int) args[0], (int) args[1]);
                    case "onConnected" -> frame.onConnected();
                    case "onDisconnected" -> frame.onDisconnected((String) args[0]);
                    case "onRetryScheduled" -> frame.onRetryScheduled((long) args[0]);
                }
            }
        });
    }

    public void disconnectFromServer() {
        if (client != null) {
            client.shutdown();
            client = null;
        }
    }

    public boolean isConnected() {
        return client != null && client.isConnected();
    }

    public boolean isConnecting() {
        return client != null && client.isConnecting();
    }

    public VersionerClient getClient() {
        return client;
    }

    public String getServerUrl() {
        return serverUrl;
    }

    // =========================================================================
    // Frame
    // =========================================================================

    private void createFrame() {
        frame = new VersionerControlCenterFrame(this);
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame == this.frame) {
            log.debug("Control center frame hidden");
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
        return new ControlCenterOptionsCfgUI(parent, this);
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        ControlCenterOptionsCfgUI optionsUI = (ControlCenterOptionsCfgUI) cfgUI;
        this.autoConnect = optionsUI.isAutoConnect();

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

    private static class ControlCenterOptionsCfgUI extends CfgUI {

        private final StartableStoppableServiceCfgUI serviceUI;
        private final CfgUI settingsUI;

        ControlCenterOptionsCfgUI(Composite parent, VersionerControlCenterSubapp subapp) {
            super(new Composite(parent, SWT.NONE));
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
            settingsUI.getPanel().setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
            settingsUI.setEnabled(!connected);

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

        boolean isAutoConnect() {
            return serviceUI.isAutoStart();
        }

        @Override
        public void apply() {
            settingsUI.apply();
        }
    }
}
