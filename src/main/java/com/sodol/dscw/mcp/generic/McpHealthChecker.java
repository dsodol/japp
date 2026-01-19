package com.sodol.dscw.mcp.generic;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ThreadFactory;

/**
 * Background health checker for registered backends (proxy mode).
 * Pings backends every 30 seconds and updates health status.
 */
public class McpHealthChecker {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final String logName;
    private final HttpClient httpClient;
    private final ProxyRegistrationStore registrationStore;
    private final Map<String, String> backendHealth;
    private final ThreadFactory threadFactory;

    private Thread healthCheckerThread;

    public McpHealthChecker(String logName, HttpClient httpClient,
                            ProxyRegistrationStore registrationStore,
                            Map<String, String> backendHealth,
                            ThreadFactory threadFactory) {
        this.logName = logName;
        this.httpClient = httpClient;
        this.registrationStore = registrationStore;
        this.backendHealth = backendHealth;
        this.threadFactory = threadFactory;
    }

    /**
     * Start the health checker thread.
     * Pings backends every 30 seconds.
     */
    public void start() {
        healthCheckerThread = threadFactory.newThread(() -> {
            while (!Thread.interrupted()) {
                for (var entry : registrationStore.getAll().entrySet()) {
                    String name = entry.getKey();
                    String address = entry.getValue().address();
                    String healthUrl = "http://" + address + "/_health";
                    try {
                        HttpResponse<Void> response = httpClient.send(
                            HttpRequest.newBuilder()
                                .uri(URI.create(healthUrl))
                                .GET()
                                .timeout(Duration.ofSeconds(5))
                                .build(),
                            HttpResponse.BodyHandlers.discarding()
                        );
                        String status = response.statusCode() == 200 ? "HEALTHY" : "UNHEALTHY";
                        String prev = backendHealth.put(name, status);
                        if (!status.equals(prev)) {
                            log.info("[{}] Backend '{}' is now {} (URL: {})", logName, name, status, healthUrl);
                        }
                    } catch (Exception e) {
                        String prev = backendHealth.put(name, "UNHEALTHY");
                        if (!"UNHEALTHY".equals(prev)) {
                            String reason = e.getMessage();
                            if (reason == null && e.getCause() != null) {
                                reason = e.getCause().getMessage();
                            }
                            if (reason == null) {
                                reason = e.toString();
                            }
                            log.info("[{}] Backend '{}' is now UNHEALTHY: {} (URL: {})", logName, name, reason, healthUrl);
                        }
                    }
                }

                try {
                    Thread.sleep(30_000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        });
        healthCheckerThread.start();
        log.debug("[{}] Health checker started (30s interval)", logName);
    }

    /**
     * Stop the health checker thread.
     */
    public void stop() {
        if (healthCheckerThread != null && healthCheckerThread.isAlive()) {
            healthCheckerThread.interrupt();
        }
    }
}
