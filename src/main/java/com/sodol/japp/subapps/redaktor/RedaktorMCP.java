package com.sodol.japp.subapps.redaktor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.dscw.mcp.generic.FileTransferListener;
import com.sodol.dscw.mcp.generic.McpServerBackend;
import com.sodol.dscw.mcp.generic.McpBackendSettingsCfg;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.env_tools.CompileToolVirtual;
import com.sodol.dscw.mcp.tools.file_tools.*;
import com.sodol.dscw.mcp.tools.git_tools.GitTool;
// Settings persistence removed - using hard-coded defaults
import com.sodol.infra.SandboxRegistryVirtual;
import com.sodol.japp.ui.HttpLogPanel_HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Headless RedaktorMCP server.
 * <p>
 * Provides sandboxed file access via MCP protocol. Extends McpServerBackend
 * and can run in standalone mode (direct access) or backend mode (via Mayak proxy).
 * <p>
 * Security model:
 * <ul>
 *   <li>All paths validated through SandboxRegistry</li>
 *   <li>Path traversal attacks blocked via toRealPath() + startsWith() check</li>
 *   <li>Real filesystem paths never appear in tool responses</li>
 * </ul>
 *
 * @see RedaktorMcpSubapp for UI-integrated version
 */
public class RedaktorMCP extends McpServerBackend {


    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    protected static final ObjectMapper JSON = new ObjectMapper();

    // State
    protected SandboxRegistryVirtual sandboxRegistry;
    protected final List<HttpLogPanel_HttpExchange> exchangeHistory = new ArrayList<>();

    public RedaktorMCP(String buildNumber) {
        this(new McpBackendSettingsCfg(), buildNumber);
    }

    public RedaktorMCP(McpBackendSettingsCfg settings, String buildNumber) {
        super(settings, "RedaktorMCP", buildNumber);
        initSandboxRegistry();
        registerTools();
        setHttpExchangeListener(this::onHttpExchange);
    }


    // =========================================================================
    // Tool Configuration
    // =========================================================================

    /**
     * Called when a tool finishes execution.
     * Override in subclass to react to tool execution (e.g., update UI).
     * Use instanceof to distinguish FileReadTool vs FileWriteTool.
     *
     * @param tool The tool that executed
     */
    protected void onToolExecuted(McpTool tool) {
        // Default: no-op. Override in RedaktorMcpSubapp for UI updates.
    }

    /**
     * Register MCP tools with this server.
     * Called from constructor after sandbox registry is initialized.
     */
    protected void registerTools() {
        SandboxRegistryVirtual reg = this.sandboxRegistry;
        var ctx = getOrCreateContext("");

        // File listing and operations
        ctx.addTool(() -> new ListDirTool(reg, false, this::onToolExecuted), ListDirTool.schema(reg));
        ctx.addTool(() -> new CopyFileTool(reg, this::onToolExecuted), CopyFileTool.schema());
        ctx.addTool(() -> new MoveFileTool(reg, this::onToolExecuted), MoveFileTool.schema());
        ctx.addTool(() -> new RenameFileTool(reg, this::onToolExecuted), RenameFileTool.schema());
        ctx.addTool(() -> new ArchiveFileTool(reg, this::onToolExecuted), ArchiveFileTool.schema());

        // Search tools
        ctx.addTool(() -> new GlobTool(reg, this::onToolExecuted), GlobTool.schema());
        ctx.addTool(() -> new GrepTool(reg, this::onToolExecuted), GrepTool.schema());

        // Build tool
        ctx.addTool(() -> new CompileToolVirtual(reg, this::onToolExecuted), CompileToolVirtual.schema());

        // Git
        ctx.addTool(() -> new GitTool(reg, this::onToolExecuted), GitTool.schema());

        // Enable file transfer with sandbox validation
        enableFileTransfer(
            "",
            (path, forUpload) -> reg.resolve(path),
            new FileTransferListener() {
                @Override
                public void onDownload(String virtualPath, java.nio.file.Path realPath, long bytes) {
                    log.info("File downloaded: {} ({} bytes)", virtualPath, bytes);
                }

                @Override
                public void onUpload(String virtualPath, java.nio.file.Path realPath, long bytes) {
                    log.info("File uploaded: {} ({} bytes)", virtualPath, bytes);
                }
            }
        );
    }

    // =========================================================================
    // Sandbox Registry
    // =========================================================================

    /**
     * Initialize the sandbox registry.
     * Base implementation creates an empty registry. Subclass overrides to load roots from settings.
     */
    protected void initSandboxRegistry() {
        sandboxRegistry = new SandboxRegistryVirtual();
        log.info("Initialized empty sandbox registry (base class)");
    }

    public SandboxRegistryVirtual getSandboxRegistry() {
        return sandboxRegistry;
    }

    public void reloadSandboxRegistry() {
        initSandboxRegistry();
        log.info("Reloaded sandbox registry");
    }

    // =========================================================================
    // Exchange Buffering
    // =========================================================================

    private void onHttpExchange(long timestamp, String method, String url,
            Map<String, String> reqHeaders, String reqBody,
            int statusCode, String statusText,
            Map<String, String> respHeaders, String respBody,
            long durationMs) {

        HttpLogPanel_HttpExchange exchange = new HttpLogPanel_HttpExchange(
            timestamp, method, url,
            reqHeaders, reqBody,
            statusCode, statusText,
            respHeaders, respBody,
            durationMs
        );

        addExchange(exchange);
    }

    /**
     * Add exchange to history. Override in subclass for UI updates.
     */
    protected void addExchange(HttpLogPanel_HttpExchange exchange) {
        exchangeHistory.add(exchange);
    }

    public List<HttpLogPanel_HttpExchange> getExchangeHistory() {
        return new ArrayList<>(exchangeHistory);
    }



}
