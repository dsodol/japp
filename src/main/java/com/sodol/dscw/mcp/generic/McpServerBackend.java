package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadFactory;

/**
 * MCP Server that can register with a proxy on startup.
 * <p>
 * Supports two modes via {@link McpBackendSettingsCfg#isStandaloneMode()}:
 * <ul>
 *   <li><b>Standalone mode</b>: Auth enabled, no proxy registration. Direct client access.</li>
 *   <li><b>Backend mode</b>: Auth disabled (proxy handles), registers with proxy on startup.</li>
 * </ul>
 *
 * @see McpServerStandalone for the base implementation
 * @see McpServerProxy for proxy mode
 */
public class McpServerBackend extends McpServerStandalone<McpBackendSettingsCfg> {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();

    private final boolean standaloneMode;
    private String externalUrl;
    private Thread registrationThread;
    private volatile boolean stopRequested = false;

    /**
     * Registration status for backend mode servers.
     */
    public enum RegistrationStatus {
        /** Standalone mode - no proxy registration */
        NOT_APPLICABLE,
        /** Registration in progress */
        CONNECTING,
        /** Successfully registered with proxy */
        CONNECTED,
        /** Registration failed after all attempts */
        FAILED
    }

    /**
     * Constructor without ThreadFactory — uses default.
     * For standalone/CLI servers.
     */
    public McpServerBackend(McpBackendSettingsCfg settings, String serverName, String serverVersion) {
        super(settings, serverName, serverVersion);
        this.standaloneMode = settings.isStandaloneMode();
    }

    /**
     * Constructor with instructions but no ThreadFactory — uses default.
     * For standalone/CLI servers.
     */
    public McpServerBackend(McpBackendSettingsCfg settings, String serverName, String serverVersion,
                            String instructions) {
        super(settings, serverName, serverVersion, instructions);
        this.standaloneMode = settings.isStandaloneMode();
    }

    /**
     * Constructor with explicit ThreadFactory.
     * For UI-hosted servers that want DSThread tracking.
     */
    public McpServerBackend(McpBackendSettingsCfg settings, String serverName, String serverVersion,
                            String instructions, ThreadFactory threadFactory) {
        super(settings, serverName, serverVersion, instructions, threadFactory);
        this.standaloneMode = settings.isStandaloneMode();
    }

    /**
     * Auth depends on mode:
     * - Standalone: use settings (typically enabled)
     * - Backend: disabled (proxy handles authentication)
     */
    @Override
    protected boolean isAuthEnabled() {
        if (standaloneMode) {
            return settings.isAuthEnabled();
        }
        return false;
    }

    /**
     * Check if running in standalone mode.
     */
    public boolean isStandaloneMode() {
        return standaloneMode;
    }

    @Override
    public void start() throws IOException {
        stopRequested = false;
        super.start();
        if (!standaloneMode) {
            registerWithProxy();
        }
    }

    @Override
    public void stop() {
        stopRequested = true;
        if (registrationThread != null && registrationThread.isAlive()) {
            registrationThread.interrupt();
        }
        super.stop();
    }

    /**
     * Get the external URL after successful proxy registration.
     * Returns null if not registered yet.
     */
    public String getExternalUrl() {
        return externalUrl;
    }

    /**
     * Get the current proxy registration status.
     */
    public RegistrationStatus getRegistrationStatus() {
        if (standaloneMode) return RegistrationStatus.NOT_APPLICABLE;
        if (externalUrl != null) return RegistrationStatus.CONNECTED;
        if (registrationThread != null && registrationThread.isAlive()) return RegistrationStatus.CONNECTING;
        return RegistrationStatus.FAILED;
    }

    /**
     * Called when registration status changes.
     * Subclasses can override to update UI.
     */
    protected void onRegistrationChanged() {
        // Default: no-op
    }

    /**
     * Register this server with the proxy.
     * Sends tool schemas along with address for proxy to cache.
     * Retries every 1 second for up to 10 seconds if proxy isn't ready.
     * Runs in background thread to avoid blocking startup.
     */
    private void registerWithProxy() {
        String proxyUrl = getSettings().getProxyUrl();
        String backendName = getSettings().getBackendName();
        String proxySecret = getSettings().getProxySecret();

        if (proxyUrl == null || backendName == null || proxySecret == null) {
            log.warn("[{}] Backend mode requires proxyUrl, backendName, and proxySecret", getServerName());
            return;
        }

        registrationThread = threadFactory.newThread(() -> {
            onRegistrationChanged();  // Status: CONNECTING

            int port = settings.getMcpPort();
            String localAddress = "localhost:" + port;

            // Collect tools from ALL contexts
            List<Map<String, Object>> contextsList = new ArrayList<>();
            for (McpContext ctx : getContexts().values()) {
                if (ctx.listTools().isEmpty()) continue;  // Skip empty contexts

                List<Map<String, Object>> toolSchemas = ctx.listTools().stream()
                    .map(s -> Map.<String, Object>of(
                        "name", s.name(),
                        "description", s.description(),
                        "inputSchema", s.inputSchema()
                    ))
                    .toList();

                contextsList.add(Map.of(
                    "name", ctx.getName(),
                    "tools", toolSchemas
                ));
            }

            Map<String, Object> bodyMap = Map.of(
                "name", backendName,
                "address", localAddress,
                "contexts", contextsList
            );

            String body;
            try {
                body = JSON.writeValueAsString(bodyMap);
            } catch (Exception e) {
                log.error("[{}] Failed to serialize registration body: {}", getServerName(), e.getMessage());
                return;
            }

            String registerUrl = proxyUrl + "/_register";

            for (int attempt = 1; attempt <= 10 && !stopRequested; attempt++) {
                log.info("[{}] Proxy registration attempt {}/10: {}", getServerName(), attempt, registerUrl);

                try {
                    HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(registerUrl))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + proxySecret)
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .timeout(Duration.ofSeconds(5))
                        .build();

                    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

                    if (response.statusCode() == 200) {
                        // Parse response for external_url or context_path
                        String responseBody = response.body();
                        try {
                            JsonNode json = JSON.readTree(responseBody);
                            if (json.has("external_url")) {
                                externalUrl = json.get("external_url").asText();
                                for (McpContext ctx : getContexts().values()) {
                                    ctx.setExternalUrl(externalUrl);
                                }
                                log.info("[{}] Registered with proxy as '{}'. External URL: {}",
                                    getServerName(), backendName, externalUrl);
                            } else {
                                String contextPath = json.has("context_path")
                                    ? json.get("context_path").asText() : "/" + backendName + "/mcp";
                                log.info("[{}] Registered with proxy as '{}' at {}",
                                    getServerName(), backendName, contextPath);
                            }
                        } catch (Exception e) {
                            log.info("[{}] Registered with proxy as '{}' (failed to parse response)",
                                getServerName(), backendName);
                        }
                        onRegistrationChanged();  // Status: CONNECTED
                        return;  // Success - exit retry loop
                    } else {
                        log.info("[{}] Registration attempt {} failed: HTTP {} - {} (URL: {})",
                            getServerName(), attempt, response.statusCode(), response.body(), registerUrl);
                    }

                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    log.debug("[{}] Registration interrupted", getServerName());
                    return;
                } catch (Exception e) {
                    String reason = e.getMessage();
                    if (reason == null && e.getCause() != null) {
                        reason = e.getCause().getMessage();
                    }
                    if (reason == null) {
                        reason = e.toString();
                    }
                    log.info("[{}] Registration attempt {} failed: {} - {} (URL: {})",
                        getServerName(), attempt, e.getClass().getSimpleName(), reason, registerUrl);
                }

                if (stopRequested) return;

                // Wait 1 second before next attempt (unless last attempt)
                if (attempt < 10) {
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        log.debug("[{}] Registration interrupted during sleep", getServerName());
                        return;
                    }
                }
            }

            // All attempts failed
            log.warn("[{}] Failed to register with proxy after 10 attempts", getServerName());
            onRegistrationChanged();  // Status: FAILED
        });
        registrationThread.start();
    }
}
