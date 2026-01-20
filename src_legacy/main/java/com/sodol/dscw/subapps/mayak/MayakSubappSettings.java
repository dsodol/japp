package com.sodol.dscw.subapps.mayak;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for MayakSubapp (MCP Proxy Server).
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code autoStart} — auto-start on application launch</li>
 *   <li>{@code port} — server port</li>
 *   <li>{@code externalUrl} — external URL for proxy endpoints</li>
 *   <li>{@code registrationSecret} — secret for backend registration</li>
 *   <li>{@code clientId} — OAuth client ID</li>
 *   <li>{@code clientSecret} — OAuth client secret</li>
 * </ul>
 */
public class MayakSubappSettings implements DS_SingleRowSettings {

    @DS_ORM protected boolean autoStart = false;
    @DS_ORM protected int port = 8080;
    @DS_ORM protected String externalUrl = "https://sodol.org";
    @DS_ORM protected String registrationSecret = "";
    @DS_ORM protected String clientId = "ds";
    @DS_ORM protected String clientSecret = "sdfhgdgfhdf";

    public boolean isAutoStart() { return autoStart; }
    public void setAutoStart(boolean autoStart) { this.autoStart = autoStart; }

    public int getPort() { return port; }
    public void setPort(int port) { this.port = port; }

    public String getExternalUrl() { return externalUrl; }
    public void setExternalUrl(String url) { this.externalUrl = url; }

    public String getRegistrationSecret() { return registrationSecret; }
    public void setRegistrationSecret(String secret) { this.registrationSecret = secret; }

    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }

    public String getClientSecret() { return clientSecret; }
    public void setClientSecret(String clientSecret) { this.clientSecret = clientSecret; }
}
