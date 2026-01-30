package com.sodol.japp.apps;

import com.sodol.dscw.mcp.dev_mcp.DevMcp;
import com.sodol.dscw.mcp.dev_mcp.DevMcpUtils;
import com.sodol.dscw.mcp.dev_mcp.DevMcpUtils2;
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

    private final DevMcp mcpServer;

    public DevMcpGuiApp(DevMcp mcpServer) {
        this.mcpServer = mcpServer;
    }

    public DevMcp getMcpServer() {
        return mcpServer;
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

    public static void main(String[] args) {
        // Capture stdout for MCP JSON-RPC, redirect System.out to stderr.
        // After this, only mcpOut writes to real stdout. Everything else goes to stderr.
        PrintStream mcpOut = DevMcpUtils.captureStdout();

        System.err.println("[DIAG] DevMcpGuiApp main() entered, PID=" + ProcessHandle.current().pid());

        // Parse args (same parser as headless DevMcp)
        var config = DevMcpUtils2.parseArgs(args);
        if (!config.useStdio()) {
            System.err.println("DevMcpGui requires --stdio flag. It is designed to be launched by Claude Code.");
            System.exit(1);
        }

        // Create MCP server (registers all tools)
        var settings = DevMcpUtils2.createSettings(config);
        var registry = DevMcpUtils.createRegistry(config);
        DevMcp server = new DevMcp(settings, registry);
        server.setStdioOut(mcpOut);

        // Create the app (before starting threads, so EOF callback has a valid reference)
        DevMcpGuiApp app = new DevMcpGuiApp(server);

        // When Claude Code disconnects (stdin EOF), close the GUI
        server.setOnEofCallback(() -> {
            log.info("MCP stdio EOF — shutting down GUI");
            Display display = Display.getDefault();
            if (display != null && !display.isDisposed()) {
                display.asyncExec(() -> {
                    Shell shell = app.getShell();
                    if (shell != null && !shell.isDisposed()) {
                        shell.close();
                    }
                });
            }
        });

        // Start MCP stdio loop on background thread (daemon — dies with JVM)
        Thread stdioThread = new Thread(server::runStdio, "mcp-stdio");
        stdioThread.setDaemon(true);
        stdioThread.start();

        // Run BaseApp on main thread (SWT event loop — blocks until window closes)
        app.run(args);
    }
}
