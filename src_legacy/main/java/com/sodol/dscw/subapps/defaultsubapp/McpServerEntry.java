package com.sodol.dscw.subapps.defaultsubapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Represents a saved MCP server configuration.
 * Used by MCPInspectorFrame for known servers list.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class McpServerEntry {

    private String name;
    private String url;
    private String clientId;
    private String clientSecret;

    public McpServerEntry() {
    }

    public McpServerEntry(String name, String url, String clientId, String clientSecret) {
        this.name = name;
        this.url = url;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getClientSecret() {
        return clientSecret;
    }

    public void setClientSecret(String clientSecret) {
        this.clientSecret = clientSecret;
    }

    /**
     * Get base URL (without /mcp path) for OAuth endpoints.
     */
    public String getBaseUrl() {
        if (url == null) return null;
        // Strip /mcp suffix if present
        if (url.endsWith("/mcp")) {
            return url.substring(0, url.length() - 4);
        }
        return url;
    }

    @Override
    public String toString() {
        return name != null ? name : url;
    }
}
