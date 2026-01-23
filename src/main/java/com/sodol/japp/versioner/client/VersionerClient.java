package com.sodol.japp.versioner.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.versioner.shared.ChangeType;
import com.sodol.japp.versioner.shared.DirEntry;
import com.sodol.japp.versioner.shared.FileEntry;
import com.sodol.japp.versioner.shared.FileInfo;
import com.sodol.japp.versioner.shared.FileUploadResult;
import com.sodol.japp.versioner.shared.FileRoot;
import com.sodol.japp.versioner.shared.FileVersion;
import com.sodol.japp.versioner.shared.TreeResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.Base64;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Reusable HTTP client for VersionerSyncServer with configurable retry support
 * and long-poll change notifications.
 *
 * Usage:
 * <pre>
 * VersionerClient client = new VersionerClient(url, RetryPolicy.limited(5));
 * client.subscribe(ChangeType.ROOTS);
 * client.setChangeListener(types -> System.out.println("Changed: " + types));
 * client.connect();
 * </pre>
 */
public class VersionerClient {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper mapper = new ObjectMapper();
    private static final long POLL_TIMEOUT_MS = 35_000; // slightly > server timeout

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

    // Long-poll support
    private volatile long knownVersion = 0;
    private ChangeListener changeListener;
    private Thread pollThread;
    private final Set<ChangeType> subscribedTypes = ConcurrentHashMap.newKeySet();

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

        // Stop polling thread
        if (pollThread != null) {
            pollThread.interrupt();
            pollThread = null;
        }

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
            // Connection test - use low-level request directly
            request("GET", "/api/roots", null, 200);

            // Success!
            connected.set(true);
            connecting.set(false);
            notifyConnected();
            log.info("Connected to Versioner server at {}", serverUrl);

            // Start long-polling if subscribed
            startPolling();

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
    // Connection Listener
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
    // Change Notifications (Long-Poll)
    // =========================================================================

    /**
     * Subscribe to change notifications for specific types.
     * Must be called before connect().
     */
    public void subscribe(ChangeType... types) {
        subscribedTypes.addAll(Arrays.asList(types));
    }

    /**
     * Set listener for change notifications.
     * Must be called before connect().
     */
    public void setChangeListener(ChangeListener listener) {
        this.changeListener = listener;
    }

    private void startPolling() {
        if (changeListener == null || subscribedTypes.isEmpty()) {
            log.debug("No change listener or subscriptions, skipping polling");
            return;
        }

        pollThread = new Thread(this::pollLoop, "VersionerClient-Poll");
        pollThread.setDaemon(true);
        pollThread.start();
        log.debug("Started change polling for types: {}", subscribedTypes);
    }

    private void pollLoop() {
        int failedAttempts = 0;

        while (connected.get() && !stopRequested.get()) {
            try {
                String types = subscribedTypes.stream()
                        .map(ChangeType::value)
                        .collect(Collectors.joining(","));
                String path = "/api/changes?since=" + knownVersion + "&types=" + types;

                String response = requestWithTimeout("GET", path, null, 200, POLL_TIMEOUT_MS);

                JsonNode node = mapper.readTree(response);
                long newVersion = node.get("version").asLong();

                if (newVersion > knownVersion) {
                    knownVersion = newVersion;
                    Set<ChangeType> changed = new HashSet<>();
                    JsonNode changedNode = node.get("changed");
                    if (changedNode != null && changedNode.isArray()) {
                        for (JsonNode t : changedNode) {
                            try {
                                changed.add(ChangeType.fromValue(t.asText()));
                            } catch (IllegalArgumentException e) {
                                log.debug("Unknown change type: {}", t.asText());
                            }
                        }
                    }
                    if (!changed.isEmpty()) {
                        notifyChangeListener(changed);
                    }
                }

                failedAttempts = 0;

            } catch (IOException e) {
                if (stopRequested.get() || Thread.currentThread().isInterrupted()) {
                    break;
                }

                failedAttempts++;
                if (!retryPolicy.shouldRetry(failedAttempts)) {
                    log.warn("Poll failed after {} attempts, stopping", failedAttempts);
                    break;
                }
                long delay = retryPolicy.getDelayForAttempt(failedAttempts);
                log.debug("Poll failed, retry in {}ms: {}", delay, e.getMessage());
                sleep(delay);
            }
        }

        log.debug("Poll loop ended");
    }

    private void notifyChangeListener(Set<ChangeType> changed) {
        if (changeListener != null) {
            try {
                log.debug("Notifying change listener: {}", changed);
                changeListener.onChanged(changed);
            } catch (Exception e) {
                log.warn("ChangeListener error", e);
            }
        }
    }

    private void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // =========================================================================
    // Public API - POJO in, POJO out
    // =========================================================================

    public List<FileRoot> getRoots() throws IOException {
        return getList("/api/roots", FileRoot.class);
    }

    public FileRoot createRoot(FileRoot root) throws IOException {
        return post("/api/roots", root, FileRoot.class);
    }

    public FileRoot updateRoot(FileRoot root) throws IOException {
        return put("/api/roots/" + root.getId(), root, FileRoot.class);
    }

    public FileEntry uploadEntry(FileEntry entry) throws IOException {
        return post("/api/entries", entry, FileEntry.class);
    }

    /**
     * Get the directory/file tree for a root.
     * @param rootId the root ID
     * @param includeDeleted if true, include soft-deleted items
     */
    public TreeResponse getTree(int rootId, boolean includeDeleted) throws IOException {
        String path = "/api/roots/" + rootId + "/tree";
        if (includeDeleted) {
            path += "?includeDeleted=true";
        }
        return get(path, TreeResponse.class);
    }

    /**
     * Get version history for a file (without content).
     */
    public List<FileVersion> getVersions(int fileId) throws IOException {
        return getList("/api/files/" + fileId + "/versions", FileVersion.class);
    }

    /**
     * Download the content of a specific version.
     */
    public byte[] downloadVersion(long versionId) throws IOException {
        return getBinary("/api/versions/" + versionId + "/content");
    }

    /**
     * Soft-delete a root and all its contents.
     */
    public void deleteRoot(int rootId) throws IOException {
        delete("/api/roots/" + rootId);
    }

    /**
     * Soft-delete a directory and all its contents.
     */
    public void deleteDir(int dirId) throws IOException {
        delete("/api/dirs/" + dirId);
    }

    /**
     * Soft-delete a file.
     */
    public void deleteFile(int fileId) throws IOException {
        delete("/api/files/" + fileId);
    }

    /**
     * Create a new directory.
     * @param rootId the root this directory belongs to
     * @param parentId parent directory ID, or null for root-level
     * @param name directory name
     */
    public DirEntry createDir(int rootId, Integer parentId, String name) throws IOException {
        DirEntry dir = new DirEntry(rootId, parentId, name);
        return post("/api/dirs", dir, DirEntry.class);
    }

    /**
     * Rename a directory.
     */
    public DirEntry renameDir(int dirId, String newName) throws IOException {
        checkConnected();
        ObjectNode body = mapper.createObjectNode();
        body.put("name", newName);
        String response = request("PUT", "/api/dirs/" + dirId, body.toString(), 200);
        return deserialize(response, DirEntry.class);
    }

    /**
     * Upload a file to a directory.
     * Creates the file record if it doesn't exist, adds a new version.
     */
    public FileUploadResult uploadFile(int dirId, String fileName, byte[] content,
            String machineName) throws IOException {
        checkConnected();

        String contentHash = computeSha256(content);
        String contentBase64 = Base64.getEncoder().encodeToString(content);

        ObjectNode body = mapper.createObjectNode();
        body.put("name", fileName);
        body.put("content", contentBase64);
        body.put("contentHash", contentHash);
        body.put("sizeBytes", content.length);
        if (machineName != null) {
            body.put("machineName", machineName);
        }

        String response = request("POST", "/api/dirs/" + dirId + "/files", body.toString(), 201);
        return deserialize(response, FileUploadResult.class);
    }

    private String computeSha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }

    // =========================================================================
    // POJO-level helpers
    // =========================================================================

    private <T extends DS_Cfg> T get(String path, Class<T> responseType) throws IOException {
        checkConnected();
        String response = request("GET", path, null, 200);
        T result = deserialize(response, responseType);
        log.debug("GET {} -> {}", path, result);
        return result;
    }

    private <T extends DS_Cfg> T post(String path, DS_Cfg body, Class<T> responseType) throws IOException {
        checkConnected();
        String response = request("POST", path, serialize(body), 201);
        T result = deserialize(response, responseType);
        log.debug("POST {} -> {}", path, result);
        return result;
    }

    private <T extends DS_Cfg> T put(String path, DS_Cfg body, Class<T> responseType) throws IOException {
        checkConnected();
        String response = request("PUT", path, serialize(body), 200);
        T result = deserialize(response, responseType);
        log.debug("PUT {} -> {}", path, result);
        return result;
    }

    private <T extends DS_Cfg> List<T> getList(String path, Class<T> elementType) throws IOException {
        checkConnected();
        String response = request("GET", path, null, 200);
        List<T> result = deserializeList(response, elementType);
        log.debug("GET {} -> {} items", path, result.size());
        return result;
    }

    private byte[] getBinary(String path) throws IOException {
        checkConnected();
        byte[] result = requestBinary("GET", path, 200);
        log.debug("GET {} -> {} bytes", path, result.length);
        return result;
    }

    private void delete(String path) throws IOException {
        checkConnected();
        request("DELETE", path, null, 204);
        log.debug("DELETE {}", path);
    }

    // =========================================================================
    // Serialization helpers
    // =========================================================================

    private String serialize(DS_Cfg obj) throws IOException {
        return mapper.writeValueAsString(obj.saveToNode());
    }

    private <T extends DS_Cfg> T deserialize(String json, Class<T> type) throws IOException {
        try {
            JsonNode node = mapper.readTree(json);
            T obj = type.getDeclaredConstructor().newInstance();
            obj.loadFromNode(node, null);
            return obj;
        } catch (ReflectiveOperationException e) {
            throw new IOException("Failed to deserialize " + type.getSimpleName(), e);
        }
    }

    private <T extends DS_Cfg> List<T> deserializeList(String json, Class<T> elementType) throws IOException {
        try {
            JsonNode array = mapper.readTree(json);
            List<T> list = new ArrayList<>();
            for (JsonNode node : array) {
                T obj = elementType.getDeclaredConstructor().newInstance();
                obj.loadFromNode(node, null);
                list.add(obj);
            }
            return list;
        } catch (ReflectiveOperationException e) {
            throw new IOException("Failed to deserialize list of " + elementType.getSimpleName(), e);
        }
    }

    // =========================================================================
    // Low-level HTTP helpers
    // =========================================================================

    private String request(String method, String path, String body, int expectedStatus) throws IOException {
        return requestWithTimeout(method, path, body, expectedStatus, 10_000);
    }

    private String requestWithTimeout(String method, String path, String body,
                                       int expectedStatus, long timeoutMs) throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(serverUrl + path))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .timeout(Duration.ofMillis(timeoutMs));

        switch (method) {
            case "GET" -> builder.GET();
            case "POST" -> builder.POST(HttpRequest.BodyPublishers.ofString(body));
            case "PUT" -> builder.PUT(HttpRequest.BodyPublishers.ofString(body));
            case "DELETE" -> builder.DELETE();
            default -> throw new IllegalArgumentException("Unsupported method: " + method);
        }

        log.trace("{} {}{}", method, serverUrl, path);

        try {
            HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != expectedStatus) {
                throw new IOException("Server returned " + response.statusCode() + ": " + response.body());
            }
            return response.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Request interrupted", e);
        }
    }

    private byte[] requestBinary(String method, String path, int expectedStatus) throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(serverUrl + path))
                .timeout(Duration.ofMillis(30_000));

        if (method.equals("GET")) {
            builder.GET();
        } else {
            throw new IllegalArgumentException("Unsupported method for binary: " + method);
        }

        log.trace("{} {}{} (binary)", method, serverUrl, path);

        try {
            HttpResponse<byte[]> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != expectedStatus) {
                throw new IOException("Server returned " + response.statusCode());
            }
            return response.body();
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
