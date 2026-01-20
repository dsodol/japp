package com.sodol.dscw.subapps.redaktor;

import com.sodol.dscw.mcp.generic.McpBackendSettings;
import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for RedaktorMcpSubapp (MCP Server Backend).
 * <p>
 * Extends McpBackendSettings to inherit MCP server configuration
 * (port, standalone/backend mode, proxy URL, etc.).
 * <p>
 * Adds Redaktor-specific settings:
 * <ul>
 *   <li>{@code autoStart} — auto-start on application launch</li>
 *   <li>{@code fileRoots} — sandboxed directories (nested collection)</li>
 * </ul>
 */
public class RedaktorMcpSubappSettings extends McpBackendSettings implements DS_SingleRowSettings {

    @DS_ORM protected boolean autoStart = false;
    @DS_ORM protected RedaktorFileRootsSettings fileRoots = new RedaktorFileRootsSettings();

    public RedaktorMcpSubappSettings() {
        super();
        // Override inherited defaults for Redaktor
        mcpPort = 43877;
        isStandaloneMode = false;  // Mayak is enabled by default
        backendName = "redaktor";
    }

    public boolean isAutoStart() { return autoStart; }
    public void setAutoStart(boolean autoStart) { this.autoStart = autoStart; }

    public RedaktorFileRootsSettings getFileRoots() { return fileRoots; }
}
