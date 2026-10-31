package com.sodol.japp.subapps.redaktor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.dscw.mcp.generic.FileTransferListener;
import com.sodol.dscw.mcp.generic.McpBackendSettingsCfg;
import com.sodol.dscw.mcp.generic.McpContext;
import com.sodol.dscw.mcp.generic.McpServerBackend;
import com.sodol.dscw.mcp.tools.AgentToolSet;
import com.sodol.dscw.mcp.tools.McpTool;
import com.sodol.dscw.mcp.tools.file_tools.ArchiveFileTool;
import com.sodol.infra.SandboxRegistry;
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
 * Offers the same tools HeadlessRider gives its agents ({@link AgentToolSet}), plus
 * archive_file and file upload/download. Extends McpServerBackend and can run in
 * standalone mode (direct access) or backend mode (via Mayak proxy).
 * <p>
 * The registry is built by the caller and fixed for the server's lifetime, because every
 * tool keeps the registry it was registered with. To change roots or path mode, build a
 * new server.
 * <ul>
 *   <li>Real paths: a SandboxRegistryRealPaths set up as for an HR session; behaves as HR</li>
 *   <li>Virtual paths: a SandboxRegistryVirtual; clients see /alias paths, never real ones</li>
 * </ul>
 *
 * @see RedaktorMcpSubapp for UI-integrated version
 */
public class RedaktorMCP extends McpServerBackend {


    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    protected static final ObjectMapper JSON = new ObjectMapper();

    // State
    protected final SandboxRegistry sandboxRegistry;
    protected final List<HttpLogPanel_HttpExchange> exchangeHistory = new ArrayList<>();

    public RedaktorMCP(McpBackendSettingsCfg settings, String buildNumber, SandboxRegistry sandboxRegistry) {
        super(settings, "RedaktorMCP", buildNumber);
        this.sandboxRegistry = sandboxRegistry;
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

    /** The context all tools live in; hosts add their own tools to it. */
    public McpContext getToolContext() {
        return getOrCreateContext("");
    }

    /**
     * Register MCP tools with this server.
     * Called from constructor after the sandbox registry is set.
     */
    protected void registerTools() {
        SandboxRegistry reg = this.sandboxRegistry;
        McpContext ctx = getToolContext();

        AgentToolSet.registerTools(ctx, reg, this::onToolExecuted);

        // Redaktor extras, not part of the HR tool set
        ctx.addTool(() -> new ArchiveFileTool(reg, this::onToolExecuted), ArchiveFileTool.schema());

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

    public SandboxRegistry getSandboxRegistry() {
        return sandboxRegistry;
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
