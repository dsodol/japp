package com.sodol.japp.subapps.dev_mcp_gui;

import com.sodol.dscw.mcp.dev_mcp.DevMcp;
import com.sodol.dscw.mcp.generic.McpContext;
import com.sodol.infra.SandboxRegistryRealPaths;
import com.sodol.japp.apps.DevMcpGuiApp;
import com.sodol.japp.core.App;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Monitoring subapp for DevMcpGui.
 * Does NOT own the MCP server — just observes tool calls from it.
 * The server is created and started by DevMcpGuiApp before subapps initialize.
 */
public class DevMcpGuiSubapp extends Subapp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    private DevMcpMonitorFrame monitorFrame;

    public DevMcpGuiSubapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        monitorFrame = new DevMcpMonitorFrame(this);
        monitorFrame.createContent();
        app.route(monitorFrame, PanelName.CENTER_LEFT);

        // Get server and registry from the app
        DevMcpGuiApp guiApp = (DevMcpGuiApp) app;
        DevMcp server = guiApp.getMcpServer();
        SandboxRegistryRealPaths registry = guiApp.getMcpRegistry();
        McpContext ctx = server.getContext("");
        Display display = app.getDisplay();

        // Initialize the Tool Explorer tab
        monitorFrame.initExplorer(ctx, registry);

        // Wire tool call listener to the invocation log
        server.setToolCallListener((toolName, durationMs, success) ->
            display.asyncExec(() -> {
                if (monitorFrame.isDisposed()) return;
                monitorFrame.addEntry(new ToolInvocationEntry(
                        LocalTime.now().format(TIME_FORMAT),
                        toolName,
                        durationMs + " ms",
                        success ? "ok" : "error"
                ));
            })
        );

        log.info("DevMcpGuiSubapp initialized, monitoring active");
    }

    @Override
    public void stopSubapp() {
        // Server lifecycle is app-level, not subapp-level
    }
}
