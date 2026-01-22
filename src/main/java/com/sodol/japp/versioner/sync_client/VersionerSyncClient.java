package com.sodol.japp.versioner.sync_client;

import com.sodol.japp.versioner.client.ConnectionListener;
import com.sodol.japp.versioner.client.RetryPolicy;
import com.sodol.japp.versioner.client.VersionerClient;
import com.sodol.japp.versioner.shared.ChangeType;
import com.sodol.japp.versioner.shared.FileEntry;
import com.sodol.japp.versioner.shared.FileRoot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

/**
 * Sync client that wraps VersionerClient with permanent retry policy.
 * Maintains a cached list of roots and notifies listener on changes.
 *
 * <p>This class handles:
 * <ul>
 *   <li>Connection with permanent retry (never gives up)</li>
 *   <li>Long-poll subscription to ROOTS changes</li>
 *   <li>Automatic refresh of cached roots on server notification</li>
 *   <li>Listener callbacks for UI updates</li>
 * </ul>
 */
public class VersionerSyncClient {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final String serverUrl;
    private VersionerClient client;
    private List<FileRoot> cachedRoots = new ArrayList<>();
    private SyncClientListener listener;

    public VersionerSyncClient(String serverUrl) {
        this.serverUrl = serverUrl;
    }

    // =========================================================================
    // Connection Management
    // =========================================================================

    /**
     * Connect to the server with permanent retry policy.
     * Non-blocking - connection happens in background.
     */
    public void connect() {
        if (client != null) {
            client.shutdown();
        }

        client = new VersionerClient(serverUrl, RetryPolicy.permanent());

        // Forward connection events to our listener
        client.setConnectionListener(new ConnectionListener() {
            @Override
            public void onConnecting(int attempt, int maxAttempts) {
                if (attempt > 1) {
                    log.error("Connection attempt {} to {}", attempt, serverUrl);
                }
                notifyConnecting(attempt);
            }

            @Override
            public void onConnected() {
                log.info("Connected to {}", serverUrl);
                // Fetch roots immediately on connect
                refreshRoots();
                notifyConnected();
            }

            @Override
            public void onDisconnected(String reason) {
                if (reason != null) {
                    log.error("Disconnected from {}: {}", serverUrl, reason);
                }
                cachedRoots.clear();
                notifyDisconnected(reason);
            }

            @Override
            public void onRetryScheduled(long delayMs) {
                log.error("Connection to {} failed, retry in {}ms", serverUrl, delayMs);
                notifyRetryScheduled(delayMs);
            }
        });

        // Subscribe to root changes and refresh on notification
        client.subscribe(ChangeType.ROOTS);
        client.setChangeListener(changedTypes -> {
            if (changedTypes.contains(ChangeType.ROOTS)) {
                log.debug("Roots changed on server, refreshing...");
                refreshRoots();
                notifyRootsChanged();
            }
        });

        client.connect();
        log.info("VersionerSyncClient connecting to {}", serverUrl);
    }

    /**
     * Disconnect from the server.
     */
    public void disconnect() {
        if (client != null) {
            client.shutdown();
            client = null;
        }
        cachedRoots.clear();
        log.info("VersionerSyncClient disconnected");
    }

    /**
     * Check if connected to the server.
     */
    public boolean isConnected() {
        return client != null && client.isConnected();
    }

    /**
     * Check if currently connecting (retry in progress).
     */
    public boolean isConnecting() {
        return client != null && client.isConnecting();
    }

    /**
     * Get the server URL.
     */
    public String getServerUrl() {
        return serverUrl;
    }

    // =========================================================================
    // Data Access
    // =========================================================================

    /**
     * Get the cached list of file roots from the server.
     * Returns an unmodifiable view of the cached data.
     */
    public List<FileRoot> getCachedRoots() {
        return Collections.unmodifiableList(cachedRoots);
    }

    /**
     * Find a root by ID from the cached list.
     * Returns null if not found.
     */
    public FileRoot getRootById(int id) {
        for (FileRoot root : cachedRoots) {
            if (root.getId() == id) {
                return root;
            }
        }
        return null;
    }

    /**
     * Refresh the cached roots from the server.
     * Called automatically on connect and on change notifications.
     */
    private void refreshRoots() {
        if (client == null || !client.isConnected()) {
            return;
        }

        try {
            cachedRoots = client.getRoots();
            log.debug("Refreshed {} roots from server", cachedRoots.size());
        } catch (IOException e) {
            log.error("Failed to refresh roots: {}", e.getMessage());
        }
    }

    // =========================================================================
    // File Upload
    // =========================================================================

    private static final DateTimeFormatter TIMESTAMP_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    /**
     * Upload a file to the server.
     *
     * @param rootId the file root ID
     * @param filePath absolute path to the file
     * @param rootLocalPath the local path of the root (to compute relative path)
     * @return the created FileEntry with server-assigned ID
     */
    public FileEntry uploadFile(int rootId, Path filePath, Path rootLocalPath) throws IOException {
        if (client == null || !client.isConnected()) {
            throw new IOException("Not connected to server");
        }

        // Read file content
        byte[] content = Files.readAllBytes(filePath);

        // Compute relative path
        Path relativePath = rootLocalPath.relativize(filePath);
        String relativePathStr = relativePath.toString().replace('\\', '/');

        // Compute SHA-256 hash
        String hash = computeSha256(content);

        // Get file attributes
        BasicFileAttributes attrs = Files.readAttributes(filePath, BasicFileAttributes.class);

        // Build FileEntry
        FileEntry entry = new FileEntry();
        entry.setFileRootId(rootId);
        entry.setRelativePath(relativePathStr);
        entry.setContent(Base64.getEncoder().encodeToString(content));
        entry.setContentHash(hash);
        entry.setSizeBytes(content.length);
        entry.setFileCreatedAt(formatTimestamp(attrs.creationTime().toInstant()));
        entry.setFileModifiedAt(formatTimestamp(attrs.lastModifiedTime().toInstant()));
        entry.setMachineName(getMachineName());
        entry.setClientReadAt(formatTimestamp(Instant.now()));

        log.info("Uploading file: {} ({} bytes)", relativePathStr, content.length);

        return client.uploadEntry(entry);
    }

    private String computeSha256(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }

    private String formatTimestamp(Instant instant) {
        return TIMESTAMP_FMT.format(instant);
    }

    private String getMachineName() {
        String name = System.getenv("COMPUTERNAME");
        if (name == null || name.isEmpty()) {
            name = System.getenv("HOSTNAME");
        }
        if (name == null || name.isEmpty()) {
            try {
                name = java.net.InetAddress.getLocalHost().getHostName();
            } catch (Exception e) {
                name = "unknown";
            }
        }
        return name;
    }

    // =========================================================================
    // Listener
    // =========================================================================

    /**
     * Set the listener for sync client events.
     */
    public void setListener(SyncClientListener listener) {
        this.listener = listener;
    }

    private void notifyConnecting(int attempt) {
        if (listener != null) {
            try {
                listener.onConnecting(attempt);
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

    private void notifyRootsChanged() {
        if (listener != null) {
            try {
                listener.onRootsChanged();
            } catch (Exception e) {
                log.warn("Listener error in onRootsChanged", e);
            }
        }
    }
}
