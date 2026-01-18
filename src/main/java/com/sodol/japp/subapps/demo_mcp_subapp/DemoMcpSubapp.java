package com.sodol.japp.subapps.demo_mcp_subapp;

import com.sodol.dscw.mcp.generic.McpContext;
import com.sodol.dscw.mcp.generic.McpServerStandalone;
import com.sodol.dscw.mcp.generic.McpSettingsCfg;
import com.sodol.dscw.mcp.tools.EchoTool;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.McpServerCfgUI;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;

public class DemoMcpSubapp implements Subapp, DS_SingleRowCfg {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final App app;

    @DS_ORM
    protected McpSettingsCfg mcpSettingsCfg = new McpSettingsCfg();

    @DS_ORM
    protected boolean autoStart = false;

    protected McpServerStandalone<McpSettingsCfg> mcpServerStandalone;

    private boolean isRunning = false;

    public DemoMcpSubapp(App app) {
        this.app = app;
        mcpSettingsCfg.setMcpPort(8079);
    }

    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        return new McpServerCfgUI(parent, mcpSettingsCfg, isRunning, autoStart,
            this::startService, this::stopService);
    }

    private void startService() {
        try {
            mcpServerStandalone.start();
            isRunning = true;
        } catch (IOException e) {
            log.error("Cannot start mcp server", e);
        }
    }

    private void stopService() {
        if (mcpServerStandalone.isRunning()) {
            mcpServerStandalone.stop();
            isRunning = false;
        }
    }

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, String persistenceSuffix) {
        return null;
    }

    @Override
    public void initSubapp() {

        this.loadCfg();

        mcpServerStandalone = new McpServerStandalone<>(mcpSettingsCfg, "demo_mcp", "1.0");
        McpContext defaultCtx = mcpServerStandalone.getOrCreateContext("");
        defaultCtx.addTool(EchoTool::new, EchoTool.schema());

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
        stopService();
    }

    @Override
    public App getApp() {
        return app;
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        McpServerCfgUI mcpServerCfgUI = (McpServerCfgUI)cfgUI;
        this.autoStart = mcpServerCfgUI.isAutoStart();
        boolean shouldRestart = mcpServerStandalone.isRunning();
        stopService();
        Subapp.super.onOptionsDlgApply(cfgUI);
        this.saveCfg();
        if (shouldRestart) {
            startService();
        }
    }
}
