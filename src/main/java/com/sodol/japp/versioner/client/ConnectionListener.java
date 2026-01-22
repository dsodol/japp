package com.sodol.japp.versioner.client;

/**
 * Callback interface for VersionerClient connection status changes.
 * Used by UI components to display connection progress.
 * 
 * All methods are called on the client's internal thread - 
 * UI code should use Display.asyncExec() if updating widgets.
 */
public interface ConnectionListener {

    /**
     * Called when a connection attempt starts.
     * @param attempt Current attempt number (1-based)
     * @param maxAttempts Maximum attempts, or -1 if infinite
     */
    void onConnecting(int attempt, int maxAttempts);

    /**
     * Called when connection is established.
     */
    void onConnected();

    /**
     * Called when disconnected (either by request or due to error).
     * @param reason Description of why disconnected, or null if user-initiated
     */
    void onDisconnected(String reason);

    /**
     * Called when a retry is scheduled after a failed attempt.
     * @param delayMs Milliseconds until next retry
     */
    void onRetryScheduled(long delayMs);
}
