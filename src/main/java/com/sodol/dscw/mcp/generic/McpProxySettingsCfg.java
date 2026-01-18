package com.sodol.dscw.mcp.generic;

/**
 * Settings for MCP servers running in proxy mode.
 * Proxy servers accept backend registrations and forward tool calls.
 */
public class McpProxySettingsCfg extends McpSettingsCfg {

    /**
     * Get the secret required for backend registration.
     * Backends must send this as Bearer token to /_register.
     */
    public String getRegistrationSecret() {
        return null;
    }

    /**
     * Get the external URL for this proxy.
     * Used by backends to build file transfer URLs.
     * Default: https://sodol.org
     */
    public String getExternalUrl() {
        return "https://sodol.org";
    }
}
