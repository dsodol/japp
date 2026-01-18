package com.sodol.japp.subapps.demo_mcp_subapp;

import com.sodol.dscw.mcp.generic.McpServerStandalone;
import com.sodol.dscw.mcp.generic.McpSettingsCfg;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.McpServerCfgUI;
import org.eclipse.swt.widgets.Composite;

public class DemoMcpSubapp implements Subapp, DS_SingleRowCfg {

    protected final App app;

    @DS_ORM
    protected McpSettingsCfg mcpSettingsCfg = new McpSettingsCfg();

    @DS_ORM
    protected boolean autoStart = false;

    protected McpServerStandalone<McpSettingsCfg> mcpServerStandalone;

    private boolean isRunning = false;

    public DemoMcpSubapp(App app) {
        this.app = app;
    }

    @Override
    public CfgUI createCfgUI(Composite parent) {
        return new McpServerCfgUI(parent, mcpSettingsCfg, isRunning, autoStart,
            this::startService, this::stopService);
    }

    private void startService() {
        isRunning = true;
        // TODO: Start McpServerStandalone
    }

    private void stopService() {
        isRunning = false;
        // TODO: Stop McpServerStandalone
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, String persistenceSuffix) {
        return null;
    }

    @Override
    public void initSubapp() {
        if (autoStart) {
            startService();
        }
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
