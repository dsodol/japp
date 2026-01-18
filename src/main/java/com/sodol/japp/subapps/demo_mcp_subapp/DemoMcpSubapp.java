package com.sodol.japp.subapps.demo_mcp_subapp;

import com.sodol.dscw.mcp.generic.McpServerStandalone;
import com.sodol.dscw.mcp.generic.McpSettingsCfg;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;

public class DemoMcpSubapp implements Subapp, DS_SingleRowCfg {

    protected final App app;

    @DS_ORM
    protected McpSettingsCfg mcpSettingsCfg = new McpSettingsCfg();

    protected McpServerStandalone mcpServerStandalone;

    private boolean isRunning = false;

    public DemoMcpSubapp(App app) {
        this.app = app;
    }

    @Override
    public CfgUI createCfgUI(Composite parent) {
        parent.setLayout(new GridLayout(1, false));

        // Start/Stop button row
        Composite btnRow = new Composite(parent, SWT.NONE);
        btnRow.setLayout(new RowLayout(SWT.HORIZONTAL));
        btnRow.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        Button startBtn = new Button(btnRow, SWT.PUSH);
        startBtn.setText("Start");
        startBtn.setEnabled(!isRunning);

        Button stopBtn = new Button(btnRow, SWT.PUSH);
        stopBtn.setText("Stop");
        stopBtn.setEnabled(isRunning);

        // Config panel
        CfgUI cfgUI = CfgEditUtils.generateUIFromCfg(parent, "MCP Settings", mcpSettingsCfg);
        cfgUI.getPanel().setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        cfgUI.setEnabled(!isRunning);

        // Button handlers (UI only for now)
        startBtn.addListener(SWT.Selection, e -> {
            isRunning = true;
            startBtn.setEnabled(false);
            stopBtn.setEnabled(true);
            cfgUI.setEnabled(false);
        });

        stopBtn.addListener(SWT.Selection, e -> {
            isRunning = false;
            startBtn.setEnabled(true);
            stopBtn.setEnabled(false);
            cfgUI.setEnabled(true);
        });

        return cfgUI;
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, String persistenceSuffix) {
        return null;
    }

    @Override
    public void initSubapp() {

    }

    @Override
    public void onFrameClosed(ContentFrame frame) {

    }

    @Override
    public boolean canCreateNew() {
        return false;
    }

    @Override
    public String getMenuLabel() {
        return "Demo Mcp";
    }

    @Override
    public void stopSubapp() {

    }

    @Override
    public App getApp() {
        return app;
    }
}
