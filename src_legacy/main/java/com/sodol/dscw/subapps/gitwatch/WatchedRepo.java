package com.sodol.dscw.subapps.gitwatch;

import java.nio.file.Path;

/**
 * Configuration for a watched git repository.
 */
public record WatchedRepo(
    Path path,              // Repository root path
    String name,            // Display name (defaults to folder name)
    int pollIntervalMs,     // Poll interval in milliseconds (default 10000)
    int debounceMs,         // Debounce time in milliseconds (default 3000)
    boolean paused          // Per-repo pause state
) {

    public static final int DEFAULT_POLL_INTERVAL_MS = 10000;  // 10 seconds
    public static final int DEFAULT_DEBOUNCE_MS = 3000;        // 3 seconds

    /**
     * Create a WatchedRepo with default settings.
     */
    public static WatchedRepo create(Path path) {
        String name = path.getFileName().toString();
        return new WatchedRepo(path, name, DEFAULT_POLL_INTERVAL_MS, DEFAULT_DEBOUNCE_MS, false);
    }

    /**
     * Create a copy with paused state changed.
     */
    public WatchedRepo withPaused(boolean paused) {
        return new WatchedRepo(path, name, pollIntervalMs, debounceMs, paused);
    }

    /**
     * Create a copy with poll interval changed.
     */
    public WatchedRepo withPollInterval(int pollIntervalMs) {
        return new WatchedRepo(path, name, pollIntervalMs, debounceMs, paused);
    }

    /**
     * Create a copy with debounce time changed.
     */
    public WatchedRepo withDebounce(int debounceMs) {
        return new WatchedRepo(path, name, pollIntervalMs, debounceMs, paused);
    }
}
