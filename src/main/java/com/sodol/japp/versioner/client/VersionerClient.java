package com.sodol.japp.versioner.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.japp.versioner.shared.FileRoot;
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
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Reusable HTTP client for VersionerSyncServer with configurable retry support.
 * 
 * Usage:
 * <pre>
 * // UI app with limited retry
 * VersionerClient client = new VersionerClient(url, RetryPolicy.limited(5));
 * client.setConnectionListener(myListener);
 * client.connect();
 * 
 * // Background service with permanent retry
 * VersionerClient client = new VersionerClient(url, RetryPolicy.permanent());
 * client.connect();  // Will retry forever
 * </pre>
 */
public class VersionerClient {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper mapper = new ObjectMapper();

    private final String serverUrl;
    private final RetryPolicy retryPolicy;
    private final HttpClient httpClient;

    private ConnectionListener listener;
    private ScheduledExecutorService retryExecutor;
    private ScheduledFuture<?> scheduledRetry;

    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean connecting = new AtomicBoolean(false);
    private final AtomicBoolean stopRequested = new AtomicBoolean(false);
    private final AtomicInteger currentAttempt = new AtomicInteger(0);

    public VersionerClient(String serverUrl, RetryPolicy retryPolicy) {
        this.serverUrl = serverUrl.endsWith("/") ? serverUrl.substring(0, serverUrl.length() - 1) : serverUrl;
        this.retryPolicy = retryPolicy;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    // =========================================================================
    // Connection Management
    // =========================================================================

    /**
     * Start connecting to the server with retry per policy.
     * Non-blocking - returns immediately, connection happens in background.
     */
    public void connect() {
        if (connected.get() || connecting.get()) {
            log.debug("Already connected or connecting");
            return;
        }

        stopRequested.set(false);
        currentAttempt.set(0);
        
        if (retryExecutor == null || retryExecutor.isShutdown()) {
            retryExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "VersionerClient-Retry");
                t.setDaemon(true);
                return t;
            });
        }

        // Start first attempt immediately
        retryExecutor.execute(this::attemptConnection);
    }

    /**
     * Disconnect from the server and stop any retry attempts.
     */
    public void disconnect() {
        stopRequested.set(true);
        
        if (scheduledRetry != null) {
            scheduledRetry.cancel(false);
            scheduledRetry = null;
        }

        connected.set(false);
        connecting.set(false);

        notifyDisconnected(null);
        log.info("Disconnected from Versioner server");
    }

    /**
     * Shutdown the client completely, releasing resources.
     */
    public void shutdown() {
        disconnect();
        if (retryExecutor != null) {
            retryExecutor.shutdownNow();
            retryExecutor = null;
        }
    }

    private void attemptConnection() {
        if (stopRequested.get()) {
            return;
        }

        connecting.set(true);
        int attempt = currentAttempt.incrementAndGet();
        
        notifyConnecting(attempt, retryPolicy.getMaxAttempts());
        log.debug("Connection attempt {} to {}", attempt, serverUrl);

        try {
            // Try to fetch roots as a connection test
            doGetRoots();
            
            // Success!
            connected.set(true);
            connecting.set(false);
            notifyConnected();
            log.info("Connected to Versioner server at {}", serverUrl);

        } catch (Exception e) {
            log.debug("Connection attempt {} failed: {}", attempt, e.getMessage());
            
            if (stopRequested.get()) {
                connecting.set(false);
                return;
            }

            if (retryPolicy.shouldRetry(attempt)) {
                long delay = retryPolicy.getDelayForAttempt(attempt);
                notifyRetryScheduled(delay);
                log.debug("Scheduling retry in {}ms", delay);
                
                scheduledRetry = retryExecutor.schedule(this::attemptConnection, delay, TimeUnit.MILLISECONDS);
            } else {
                // Max attempts reached
                connecting.set(false);
                notifyDisconnected("Connection failed after " + attempt + " attempts: " + e.getMessage());
                log.warn("Connection failed after {} attempts", attempt);
            }
        }
    }

    public boolean isConnected() {
        return connected.get();
    }

    public boolean isConnecting() {
        return connecting.get();
    }

    public String getServerUrl() {
        return serverUrl;
    }

    // =========================================================================
    // Listener
    // =========================================================================

    public void setConnectionListener(ConnectionListener listener) {
        this.listener = listener;
    }

    private void notifyConnecting(int attempt, int maxAttempts) {
        if (listener != null) {
            try {
                listener.onConnecting(attempt, maxAttempts);
            } catch (Exception e) {
                log.warn("Listener error in onConnecting", e);
            }
        }
    }

    private void notifyConnected() {
        if (listener != null) {
            try {
                listener.onConnected();
            } catch (Exception e) {
                log.warn("Listener error in onConnected", e);
            }
        }
    }

    private void notifyDisconnected(String reason) {
        if (listener != null) {
            try {
                listener.onDisconnected(reason);
            } catch (Exception e) {
                log.warn("Listener error in onDisconnected", e);
            }
        }
    }

    private void notifyRetryScheduled(long delayMs) {
        if (listener != null) {
            try {
                listener.onRetryScheduled(delayMs);
            } catch (Exception e) {
                log.warn("Listener error in onRetryScheduled", e);
            }
        }
    }

    // =========================================================================
    // HTTP Operations
    // =========================================================================

    /**
     * Get all file roots from the server.
     * @throws IOException if not connected or request fails
     */
    public List<FileRoot> getRoots() throws IOException {
        checkConnected();
        return doGetRoots();
    }

    private List<FileRoot> doGetRoots() throws IOException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(serverUrl + "/api/roots"))
                .GET()
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(10))
                .build();

        log.trace("GET {}/api/roots", serverUrl);
        
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                throw new IOException("Server returned " + response.statusCode() + ": " + response.body());
            }

            JsonNode array = mapper.readTree(response.body());
            List<FileRoot> roots = new ArrayList<>();

            for (JsonNode node : array) {
                FileRoot root = new FileRoot();
                root.loadFromNode(node, null);
                roots.add(root);
            }

            log.debug("Received {} roots from server", roots.size());
            return roots;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Request interrupted", e);
        }
    }

    /**
     * Create a new file root on the server.
     * @throws IOException if not connected or request fails
     */
    public FileRoot createRoot(FileRoot root) throws IOException {
        checkConnected();

        String json = mapper.writeValueAsString(root.saveToNode());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(serverUrl + "/api/roots"))
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(10))
                .build();

        log.trace("POST {}/api/roots: {}", serverUrl, json);

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 201) {
                throw new IOException("Server returned " + response.statusCode() + ": " + response.body());
            }

            JsonNode node = mapper.readTree(response.body());
            FileRoot created = new FileRoot();
            created.loadFromNode(node, null);

            log.debug("Created root: {}", created);
            return created;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Request interrupted", e);
        }
    }

    /**
     * Update an existing file root on the server.
     * @throws IOException if not connected or request fails
     */
    public FileRoot updateRoot(FileRoot root) throws IOException {
        checkConnected();

        String json = mapper.writeValueAsString(root.saveToNode());

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(serverUrl + "/api/roots/" + root.getId()))
                .PUT(HttpRequest.BodyPublishers.ofString(json))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(10))
                .build();

        log.trace("PUT {}/api/roots/{}: {}", serverUrl, root.getId(), json);

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                throw new IOException("Server returned " + response.statusCode() + ": " + response.body());
            }

            JsonNode node = mapper.readTree(response.body());
            FileRoot updated = new FileRoot();
            updated.loadFromNode(node, null);

            log.debug("Updated root: {}", updated);
            return updated;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Request interrupted", e);
        }
    }

    private void checkConnected() throws IOException {
        if (!connected.get()) {
            throw new IOException("Not connected to server");
        }
    }
}
