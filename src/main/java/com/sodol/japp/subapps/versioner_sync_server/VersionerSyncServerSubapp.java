package com.sodol.japp.subapps.versioner_sync_server;

import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_No_UI_Gen;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.StartableStoppableServiceCfgUI;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Subapp for Versioner database synchronization.
 * Manages a PostgreSQL connection and provides a monitoring frame.
 */
public class VersionerSyncServerSubapp extends Subapp implements DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Connection settings (persisted, shown in options dialog)
    @DS_ORM
    protected String host = "192.168.1.55";

    @DS_ORM
    protected int port = 5432;

    @DS_ORM
    protected String database = "versioner";

    @DS_ORM
    protected String username = "versioner";

    @DS_ORM
    protected String password = "versioner";

    // Auto-connect flag (persisted, but handled by custom UI, not auto-generated)
    @DS_ORM
    @DS_No_UI_Gen
    protected boolean autoConnect = false;

    // Server instance
    protected VersionerSyncServer server;

    // Monitor frame (singleton)
    private VersionerSyncServerFrame monitorFrame;

    public VersionerSyncServerSubapp(App app) {
        super(app);
    }

    // =========================================================================
    // Subapp Lifecycle
    // =========================================================================

    @Override
    public void initSubapp() {
        this.loadCfg();

        this.server = new VersionerSyncServer();

        createMonitorFrame();

        if (autoConnect) {
            connectService();
        }

        log.debug("VersionerSyncServerSubapp initialized");
    }

    @Override
    public void stopSubapp() {
        disconnectService();
        log.debug("VersionerSyncServerSubapp stopped");
    }

    @Override
    public void saveSubapp() {
        this.saveCfg();
    }

    // =========================================================================
    // Service Control
    // =========================================================================

    public void connectService() {
        server.connect(host, port, database, username, password);
        if (monitorFrame != null && !monitorFrame.isDisposed()) {
            monitorFrame.updateStatus();
        }
    }

    public void disconnectService() {
        server.disconnect();
        if (monitorFrame != null && !monitorFrame.isDisposed()) {
            monitorFrame.updateStatus();
        }
    }

    public boolean isConnected() {
        return server != null && server.isConnected();
    }

    public VersionerSyncServer getServer() {
        return server;
    }

    // =========================================================================
    // Monitor Frame
    // =========================================================================

    private void createMonitorFrame() {
        monitorFrame = new VersionerSyncServerFrame(this);
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame == monitorFrame) {
            log.debug("Versioner monitor frame hidden");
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
        return new VersionerOptionsCfgUI(parent, this);
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        VersionerOptionsCfgUI optionsUI = (VersionerOptionsCfgUI) cfgUI;
        this.autoConnect = optionsUI.isAutoConnect();

        boolean wasConnected = isConnected();
        disconnectService();

        cfgUI.apply();

        this.saveCfg();

        if (wasConnected) {
            connectService();
        }
    }

    // =========================================================================
    // Custom Options UI
    // =========================================================================

    private static class VersionerOptionsCfgUI extends CfgUI {

        private final StartableStoppableServiceCfgUI serviceUI;
        private final CfgUI settingsUI;

        VersionerOptionsCfgUI(Composite parent, VersionerSyncServerSubapp subapp) {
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

            // Auto-generated settings UI for host, port, database, username, password
            settingsUI = CfgEditUtils.generateUIFromCfg(getPanel(), "Database Settings", subapp);
            settingsUI.getPanel().setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
            settingsUI.setEnabled(!connected);

            // Wire buttons
            serviceUI.getStartButton().addListener(SWT.Selection, e -> {
                serviceUI.getStartButton().setEnabled(false);
                serviceUI.getStopButton().setEnabled(true);
                settingsUI.setEnabled(false);
                subapp.connectService();
            });

            serviceUI.getStopButton().addListener(SWT.Selection, e -> {
                serviceUI.getStartButton().setEnabled(true);
                serviceUI.getStopButton().setEnabled(false);
                settingsUI.setEnabled(true);
                subapp.disconnectService();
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
