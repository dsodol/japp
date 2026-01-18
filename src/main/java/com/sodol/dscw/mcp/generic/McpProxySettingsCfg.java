package com.sodol.dscw.mcp.generic;

import com.sodol.japp.core.Globals;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * Settings for MCP servers running in proxy mode.
 * Proxy servers accept backend registrations and forward tool calls.
 */
public class McpProxySettingsCfg extends McpSettingsCfg {

    /**
     * Get the secret required for backend registration.
     * Backends must send this as Bearer token to /_register.
     */
    @DS_ORM protected String registrationSecret = Globals.MAYAK_SECRET_DEFAULT;

    /**
     * Get the external URL for this proxy.
     * Used by backends to build file transfer URLs.
     * Default: https://sodol.org
     */
    @DS_ORM protected String externalUrl = Globals.MAYAK_EXTERNAL_URL_DEFAULT;

    public McpProxySettingsCfg() {
        this.mcpPort = Globals.MAYAK_PORT_DEFAULT;
    }

    public String getExternalUrl() {
        return externalUrl;
    }

    public void setExternalUrl(String externalUrl) {
        this.externalUrl = externalUrl;
    }

    public String getRegistrationSecret() {
        return registrationSecret;
    }

    public void setRegistrationSecret(String registrationSecret) {
        this.registrationSecret = registrationSecret;
    }
}
