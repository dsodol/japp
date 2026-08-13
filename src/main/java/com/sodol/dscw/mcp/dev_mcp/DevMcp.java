package com.sodol.dscw.mcp.dev_mcp;

import com.sodol.dscw.mcp.generic.McpContext;
import com.sodol.dscw.mcp.generic.McpServerStdio;
import com.sodol.dscw.mcp.tools.EchoTool;
//import com.sodol.dscw.mcp.tools.conversation_tools.*;

import com.sodol.dscw.mcp.tools.debug_tools.*;
import com.sodol.dscw.mcp.tools.env_tools.*;
import com.sodol.dscw.mcp.tools.file_tools.*;
import com.sodol.dscw.mcp.tools.git_tools.GitTool;

import com.sodol.infra.SandboxRegistryRealPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * DevMcp - Development MCP Server for Claude Code.
 *
 * Provides file, build, debug, and collaboration tools within sandboxed directory roots.
 * Designed for local development use.
 *
 *
 * Required:
 *   --wd PATH          Working directory (required)
 *
 * Options:
 *   --stdio            Run stdio message loop (for Claude Code integration)
 *   --http             Start HTTP server
 *   --connect-to-proxy Register with Mayak proxy (implies HTTP)
 *   --port PORT        HTTP server port (default: 8081 or from DEV_MCP_PORT env)
 *
 * Environment Variables:
 *   DEV_MCP_PORT         HTTP server port (default: 8081)
 *   DEV_MCP_PROXY_URL    Proxy URL for registration (default: http://localhost:8080)
 *   DEV_MCP_PROXY_SECRET Proxy registration secret (default: secret)
 *
 * Example Claude Code config:
 *
 *         "ds-dev-mcp": {
 *           "command": "java",
 *           "args": [
 *             "--enable-native-access=ALL-UNNAMED",
 *             "--class-path",
 *             "C:\\Users\\dsodo\\project\\2026\\dscw\\lib_light\\*",
 *             "C:\\Users\\dsodo\\project\\2026\\dscw\\src\\main\\java\\com\\sodol\\dscw\\mcp\\dev_mcp\\DevMcp.java",
 *             "--stdio",
 *             "--wd",
 *             "C:\\Users\\dsodo\\project\\2026\\dscw",
 *             "C:\\Users\\dsodo\\project\\2026\\dscw",
 *             "C:\\Users\\dsodo\\project\\2026\\test_git_dir"
 *           ]
 *         }
 *
 * Note lib_light: DevMcp is designed to run from source. App lib contains huge jars which cause long delay at start when run this way.
 *
 *
 */

/*
          "ds-dev-mcp": {
            "command": "java",
            "args": [
              "--enable-native-access=ALL-UNNAMED",
              "--class-path",
              "C:\\Users\\dsodo\\project\\2026\\dscw\\lib_light\\*",
              "C:\\Users\\dsodo\\project\\2026\\dscw\\src\\main\\java\\com\\sodol\\dscw\\mcp\\dev_mcp\\DevMcp.java",
              "--stdio",
              "--wd",
              "C:\\Users\\dsodo\\project\\2026\\dscw",
              "C:\\Users\\dsodo\\project\\2026\\dscw",
              "C:\\Users\\dsodo\\project\\2026\\test_git_dir"
            ]
          }

 */

public class DevMcp extends McpServerStdio {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final String VERSION = "1.0.0";

    private final SandboxRegistryRealPaths registry;
    private final FileSnapshotStore snapshots = new FileSnapshotStore();

    public DevMcp(DevMcpSettingsCfg settings, SandboxRegistryRealPaths registry) {
        super(settings, "DevMcp", VERSION, "File operations MCP server for development");
        this.registry = registry;
        registerTools();
    }

    private void registerTools() {
        McpContext ctx = getContext("");

        ctx.addTool(() -> new EchoTool(), EchoTool.schema());

        // ═══════════════════════════════════════════════════════════════════
        // FILE TOOLS
        // ═══════════════════════════════════════════════════════════════════
        ctx.addTool(() -> new ListDirTool(registry, false, null), ListDirTool.schema(registry));
        ctx.addTool(() -> new ReadFileTool(registry, snapshots, null), ReadFileTool.schema());
        ctx.addTool(() -> new WriteFileTool(registry, snapshots, null), WriteFileTool.schema());
        ctx.addTool(() -> new EditFileTool(registry, snapshots, null), EditFileTool.schema());
        ctx.addTool(() -> new CopyFileTool(registry, null), CopyFileTool.schema());
        ctx.addTool(() -> new MoveFileTool(registry, null), MoveFileTool.schema());
        ctx.addTool(() -> new RenameFileTool(registry, null), RenameFileTool.schema());
        ctx.addTool(() -> new DeleteFileTool(registry, null), DeleteFileTool.schema());
        ctx.addTool(() -> new CreateDirTool(registry, null), CreateDirTool.schema());
        ctx.addTool(() -> new GlobTool(registry, null), GlobTool.schema());
        ctx.addTool(() -> new GrepTool(registry, null), GrepTool.schema());
        ctx.addTool(() -> new FileExistsTool(registry, null), FileExistsTool.schema());
        ctx.addTool(() -> new FileInfoTool(registry, null), FileInfoTool.schema());
        ctx.addTool(() -> new TailFileTool(registry, null), TailFileTool.schema());
        ctx.addTool(() -> new DiffTool(registry, null), DiffTool.schema());
        ctx.addTool(() -> new DeltaTool(registry, snapshots, null), DeltaTool.schema());
        ctx.addTool(() -> new WebgetTool(registry, null), WebgetTool.schema());

        // ═══════════════════════════════════════════════════════════════════
        // GIT TOOLS
        // ═══════════════════════════════════════════════════════════════════
        ctx.addTool(() -> new GitTool(registry, null), GitTool.schema());

        // ═══════════════════════════════════════════════════════════════════
        // ENV TOOLS
        // ═══════════════════════════════════════════════════════════════════

        ctx.addTool(() -> new CompileTool(registry, null), CompileTool.schema());
        ctx.addTool(() -> new CleanTool(registry, null), CleanTool.schema());
        ctx.addTool(() -> new RunTool(registry, null), RunTool.schema());
        ctx.addTool(() -> new ListAppsTool(registry, null), ListAppsTool.schema());
        ctx.addTool(() -> new GenerateIconTool(registry, null), GenerateIconTool.schema());
        ctx.addTool(() -> new PngToIcoTool(registry, null), PngToIcoTool.schema());
        ctx.addTool(() -> new RunJavaSourceTool(registry, null), RunJavaSourceTool.schema());
        ctx.addTool(() -> new IsProcessRunningTool(null), IsProcessRunningTool.schema());
        ctx.addTool(() -> new KillProcessTool(null), KillProcessTool.schema());
        ctx.addTool(() -> new HttpRequestTool(null), HttpRequestTool.schema());

        // ═══════════════════════════════════════════════════════════════════
        // DEBUG TOOLS
        // ═══════════════════════════════════════════════════════════════════

        ctx.addTool(() -> new DebugConnectTool(null), DebugConnectTool.schema());

        ctx.addTool(() -> new DebugDisconnectTool(null), DebugDisconnectTool.schema());
        ctx.addTool(() -> new DebugStatusTool(null), DebugStatusTool.schema());

        ctx.addTool(() -> new DebugThreadsTool(null), DebugThreadsTool.schema());
        ctx.addTool(() -> new DebugSuspendTool(null), DebugSuspendTool.schema());
        ctx.addTool(() -> new DebugResumeTool(null), DebugResumeTool.schema());
        ctx.addTool(() -> new DebugContinueTool(null), DebugContinueTool.schema());
        ctx.addTool(() -> new DebugStepOverTool(null), DebugStepOverTool.schema());
        ctx.addTool(() -> new DebugStepIntoTool(null), DebugStepIntoTool.schema());
        ctx.addTool(() -> new DebugStepOutTool(null), DebugStepOutTool.schema());
        ctx.addTool(() -> new DebugBreakTool(null), DebugBreakTool.schema());
        ctx.addTool(() -> new DebugBreaksTool(null), DebugBreaksTool.schema());
        ctx.addTool(() -> new DebugDeleteTool(null), DebugDeleteTool.schema());
        ctx.addTool(() -> new DebugStackTool(null), DebugStackTool.schema());
        ctx.addTool(() -> new DebugFrameTool(null), DebugFrameTool.schema());
        ctx.addTool(() -> new DebugLocalsTool(null), DebugLocalsTool.schema());
        ctx.addTool(() -> new DebugEvalTool(null), DebugEvalTool.schema());


        // ═══════════════════════════════════════════════════════════════════
        // CONVERSATION TOOLS
        // ═══════════════════════════════════════════════════════════════════
/*
        ctx.addTool(() -> new ConversationStartTool(registry, null), ConversationStartTool.schema());
        ctx.addTool(() -> new ConversationJoinTool(registry, null), ConversationJoinTool.schema());
        ctx.addTool(() -> new ConversationSendTool(registry, null), ConversationSendTool.schema());
        ctx.addTool(() -> new ConversationReadTool(registry, null), ConversationReadTool.schema());
        ctx.addTool(() -> new ConversationStatusTool(registry, null), ConversationStatusTool.schema());
        ctx.addTool(() -> new ConversationLeaveTool(registry, null), ConversationLeaveTool.schema());

        log.info("Registered {} tools", ctx.getToolNames().size());
*/

    }

    public static void main(String[] args) {
        // DIAGNOSTIC: immediate output before any initialization
        System.err.println("[DIAG] DevMcp main() entered, PID=" + ProcessHandle.current().pid());
        System.err.flush();

        var config = DevMcpUtils2.parseArgs(args);
        DevMcpUtils2.initLogging(config, DevMcp.class);
        DevMcpUtils.logProcessTree();

        var settings = DevMcpUtils2.createSettings(config);
        var registry = DevMcpUtils.createRegistry(config);

        log.info("DevMcp starting with {} roots:", config.roots().size());
        for (String root : config.roots()) {
            log.info("  - {}", root);
        }

        try {
            DevMcp server = new DevMcp(settings, registry);

            if (config.useHttp()) {
                server.start();
                log.info("HTTP server started on port {}", config.port());
            }

            if (config.useStdio()) {
                log.info("Startup complete");
                DevMcpUtils2.runStdioLoopWithHandler(server::handleMessage);
            } else {
                log.info("Startup complete");
                log.info("HTTP server running. Press Ctrl+C to stop.");
                Thread.currentThread().join();
            }
        } catch (Exception e) {
            log.error("Failed to start DevMcp: {}", e.getMessage(), e);
            System.exit(1);
        }
    }
}
