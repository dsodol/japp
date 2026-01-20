package com.sodol.dscw.ui;

import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Random;

/**
 * Watches a file for changes by periodically checking its modification timestamp.
 * Calls a callback when the file changes.
 *
 * Usage:
 *   FileChangeWatcher watcher = new FileChangeWatcher(display, this::onFileChanged);
 *   watcher.watchFile(path);  // Start watching
 *   watcher.stop();           // Pause (e.g., when tab hidden)
 *   watcher.start();          // Resume
 *   watcher.dispose();        // Stop permanently
 */
public class FileChangeWatcher {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int BASE_INTERVAL = 9000;   // 9 seconds
    private static final int RANDOM_RANGE = 2000;   // +0-2 seconds (9-11 sec total)
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Display display;
    private final Runnable onChange;
    private final Random random = new Random();

    private Path file;
    private long lastModified;
    private boolean running;
    private boolean disposed;

    public FileChangeWatcher(Display display, Runnable onChange) {
        this.display = display;
        this.onChange = onChange;
    }

    /**
     * Start watching a file. Stores initial modification time and schedules checks.
     */
    public void watchFile(Path file) {
        if (disposed) {
            return;
        }

        this.file = file;
        this.lastModified = getLastModified(file);
        this.running = true;

        log.debug("Watching file: {} (lastModified={})", file, lastModified);
        scheduleNextCheck();
    }

    /**
     * Resume checking (e.g., when tab becomes visible).
     */
    public void start() {
        if (disposed || file == null) {
            return;
        }

        if (!running) {
            running = true;
            log.trace("Resumed watching: {}", file);
            scheduleNextCheck();
        }
    }

    /**
     * Pause checking (e.g., when tab hidden).
     */
    public void stop() {
        if (running) {
            running = false;
            log.trace("Paused watching: {}", file);
        }
    }

    /**
     * Stop watching permanently. Cannot be restarted after this.
     */
    public void dispose() {
        disposed = true;
        running = false;
        file = null;
        log.trace("Disposed FileChangeWatcher");
    }

    /**
     * Check immediately (for testing or manual refresh).
     */
    public void checkNow() {
        if (disposed || file == null) {
            return;
        }
        checkForChanges();
    }

    /**
     * Get the file being watched.
     */
    public Path getFile() {
        return file;
    }

    /**
     * Schedule the next check with randomized interval.
     */
    private void scheduleNextCheck() {
        if (disposed || !running || display.isDisposed()) {
            return;
        }

        int interval = BASE_INTERVAL + random.nextInt(RANDOM_RANGE);
        display.timerExec(interval, this::onTimer);
    }

    /**
     * Timer callback - check for changes and reschedule.
     */
    private void onTimer() {
        if (disposed || !running || display.isDisposed()) {
            return;
        }

        checkForChanges();
        scheduleNextCheck();
    }

    /**
     * Check if file has changed since last check.
     */
    private void checkForChanges() {
        if (file == null) {
            return;
        }

        long currentModified = getLastModified(file);
        if (currentModified != lastModified && currentModified > 0) {
            log.info("File changed: {} (was {}, now {})",
                    file.getFileName(), formatTime(lastModified), formatTime(currentModified));
            lastModified = currentModified;

            if (onChange != null) {
                onChange.run();
            }
        }
    }

    /**
     * Get file modification time, or 0 if file doesn't exist.
     */
    private long getLastModified(Path path) {
        try {
            if (Files.exists(path)) {
                return Files.getLastModifiedTime(path).toMillis();
            }
        } catch (Exception e) {
            log.warn("Failed to get lastModified for {}: {}", path, e.getMessage());
        }
        return 0;
    }

    /**
     * Format epoch millis as HH:mm:ss for logging.
     */
    private String formatTime(long millis) {
        if (millis <= 0) {
            return "unknown";
        }
        LocalDateTime time = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault());
        return time.format(TIME_FORMAT);
    }
}
