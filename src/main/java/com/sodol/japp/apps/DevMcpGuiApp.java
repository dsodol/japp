package com.sodol.japp.apps;

import com.sodol.dscw.mcp.dev_mcp.DevMcp;
import com.sodol.dscw.mcp.dev_mcp.DevMcpUtils;
import com.sodol.dscw.mcp.dev_mcp.DevMcpUtils2;
import com.sodol.infra.SandboxRegistryRealPaths;
import com.sodol.japp.subapps.dev_mcp_gui.DevMcpGuiSubapp;
import com.sodol.japp.core.BaseApp;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.PrintStream;
import java.lang.invoke.MethodHandles;

/**
 * DevMcp with full japp GUI.
 * <p>
 * Launched by Claude Code as an MCP server (stdio mode).
 * Runs the same 56 DevMcp tools on a background thread while providing
 * a full BaseApp GUI (FileBrowser, TextEditor, all subapps) on the main thread.
 * <p>
 * Requires --stdio flag. Exit with error if launched without it.
 */
public class DevMcpGuiApp extends BaseApp {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final PrintStream mcpOut;
    private DevMcp mcpServer;
    private SandboxRegistryRealPaths mcpRegistry;

    public DevMcpGuiApp(PrintStream mcpOut) {
        this.mcpOut = mcpOut;
    }

    public DevMcp getMcpServer() {
        return mcpServer;
    }

    public SandboxRegistryRealPaths getMcpRegistry() {
        return mcpRegistry;
    }

    @Override
    protected void enforceSingleInstance() {
        // Allow multiple instances — each Claude Code session needs its own MCP server
    }

    @Override
    public boolean isNoDebugApiFlag() {
        return true;
    }

    @Override
    protected boolean isSubappAlwaysEnabled(String className) {
        if (className.equalsIgnoreCase(DevMcpGuiSubapp.class.getName())) {
            return true;
        }
        return false;
    }

    @Override
    public void initArgsAndLogging(String[] args) {
        super.initArgsAndLogging(args);
        initMcpServer(args);
    }

    private void initMcpServer(String[] args) {
        log.info("Initializing MCP server");

        var config = DevMcpUtils2.parseArgs(args);
        if (!config.useStdio()) {
            log.error("DevMcpGui requires --stdio mode");
            System.err.println("DevMcpGui requires --stdio flag. It is designed to be launched by Claude Code.");
            System.exit(1);
        }

        var settings = DevMcpUtils2.createSettings(config);
        this.mcpRegistry = new SandboxRegistryRealPaths(
                config.roots().get(0),
                config.roots().toArray(new String[0])
        );
        log.info("Sandbox registry created, currentDirectory={}, roots={}", config.roots().get(0), config.roots());

        this.mcpServer = new DevMcp(settings, mcpRegistry);
        mcpServer.setStdioOut(mcpOut);

        mcpServer.setOnEofCallback(() -> {
            log.info("MCP stdio EOF — shutting down GUI");
            Display display = Display.getDefault();
            if (display != null && !display.isDisposed()) {
                display.asyncExec(() -> {
                    Shell shell = getShell();
                    if (shell != null && !shell.isDisposed()) {
                        shell.close();
                    }
                });
            }
        });

        Thread stdioThread = new Thread(mcpServer::runStdio, "mcp-stdio");
        stdioThread.setDaemon(true);
        stdioThread.start();

        log.info("MCP stdio thread started");
    }

    public static void main(String[] args) {
        // Capture stdout for MCP JSON-RPC, redirect System.out to stderr.
        // Must be first — before anything writes to stdout.
        PrintStream mcpOut = DevMcpUtils.captureStdout();

        DevMcpGuiApp app = new DevMcpGuiApp(mcpOut);
        app.run(args);
    }
}
