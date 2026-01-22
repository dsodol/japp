package com.sodol.japp.versioner.sync_client;

/**
 * Listener interface for VersionerSyncClient events.
 * All methods are called from background threads - UI code must use Display.asyncExec().
 */
public interface SyncClientListener {

    /**
     * Called when a connection attempt starts.
     * With permanent retry policy, this will be called indefinitely until connected.
     *
     * @param attempt the current attempt number (1, 2, 3, ...)
     */
    void onConnecting(int attempt);

    /**
     * Called when connection is established.
     * At this point, cached roots have been fetched from the server.
     */
    void onConnected();

    /**
     * Called when disconnected from the server.
     *
     * @param reason the reason for disconnection, or null if intentional
     */
    void onDisconnected(String reason);

    /**
     * Called when a retry is scheduled after a failed connection attempt.
     *
     * @param delayMs milliseconds until next retry
     */
    void onRetryScheduled(long delayMs);

    /**
     * Called when roots have been refreshed from the server.
     * This happens on initial connect and after long-poll change notifications.
     */
    void onRootsChanged();
}
