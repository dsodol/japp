package com.sodol.dscw.mcp.generic;


import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * Settings for MCP servers running in backend mode.
 * Backend servers register with a proxy on startup.
 * <p>
 * Can also run in standalone mode (no proxy registration) via {@link #isStandaloneMode()}.
 */
public class McpBackendSettingsCfg extends McpSettingsCfg implements DS_Cfg {

    @DS_ORM
    protected boolean isStandaloneMode;
    @DS_ORM protected String backendName;
    @DS_ORM protected String proxyUrl;
    @DS_ORM protected String proxySecret;

    public McpBackendSettingsCfg() {
        isStandaloneMode = false;
        backendName = "backend";
        proxyUrl = "http://192.168.1.55:8080";
        proxySecret = "mayak-secret-change-me";
    }

    /**
     * Get the backend name for registration.
     * This becomes the context path on the proxy: /{name}/mcp
     */


    public String getBackendName() {
        return backendName;
    }

    public void setBackendName(String backendName) {
        this.backendName = backendName;
    }

    /**
     * Whether to run in standalone mode.
     * <ul>
     *   <li>Standalone (true): auth enabled, no proxy registration</li>
     *   <li>Backend (false): auth disabled, registers with proxy</li>
     * </ul>
     * Default: false (backend mode).
     */

    public boolean isStandaloneMode() {
        return isStandaloneMode;
    }

    public void setStandaloneMode(boolean standaloneMode) {
        isStandaloneMode = standaloneMode;
    }

    /**
     * Get the registration secret.
     * Sent as Bearer token to proxy's /_register endpoint.
     */

    public String getProxySecret() {
        return proxySecret;
    }

    public void setProxySecret(String proxySecret) {
        this.proxySecret = proxySecret;
    }

    /**
     * Get the proxy URL to register with.
     * Example: "http://192.168.1.17:8080"
     */


    public String getProxyUrl() {
        return proxyUrl;
    }

    public void setProxyUrl(String proxyUrl) {
        this.proxyUrl = proxyUrl;
    }


}
