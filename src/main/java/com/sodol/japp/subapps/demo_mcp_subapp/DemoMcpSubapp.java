package com.sodol.japp.subapps.demo_mcp_subapp;

import com.sodol.dscw.mcp.generic.McpServerStandalone;
import com.sodol.dscw.mcp.generic.McpSettingsCfg;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;

public class DemoMcpSubapp implements Subapp, DS_SingleRowCfg {

    protected final App app;

    @DS_ORM
    protected McpSettingsCfg mcpSettingsCfg = new McpSettingsCfg();

    protected McpServerStandalone mcpServerStandalone;

    public DemoMcpSubapp(App app) {
        this.app = app;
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
