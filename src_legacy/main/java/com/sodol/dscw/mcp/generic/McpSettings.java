package com.sodol.dscw.mcp.generic;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_Settings;

/**
 * MCP server configuration base class.
 * Provides defaults. Subclasses override to read from their configuration source.
 */
public class McpSettings implements DS_Settings {

    @DS_ORM protected int mcpPort;
    @DS_ORM protected boolean isAuthEnabled;
    @DS_ORM protected String authClientId;
    @DS_ORM protected String authClientSecret;

    public McpSettings() {
        mcpPort = 43875;
        isAuthEnabled = true;
        authClientId = "ds";
        authClientSecret = "sdfhgdgfhdf";
    }

    public String getAuthClientId() {
        return authClientId;
    }

    public void setAuthClientId(String authClientId) {
        this.authClientId = authClientId;
    }

    public String getAuthClientSecret() {
        return authClientSecret;
    }

    public void setAuthClientSecret(String authClientSecret) {
        this.authClientSecret = authClientSecret;
    }

    public boolean isAuthEnabled() {
        return isAuthEnabled;
    }

    public void setAuthEnabled(boolean authEnabled) {
        isAuthEnabled = authEnabled;
    }

    public int getMcpPort() {
        return mcpPort;
    }

    public void setMcpPort(int mcpPort) {
        this.mcpPort = mcpPort;
    }
}
