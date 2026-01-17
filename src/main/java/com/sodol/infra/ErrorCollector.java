package com.sodol.infra;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Collects ERROR level log events for display in UI alert system.
 * Implements UIAppender.LogListener to receive events directly from the logging system.
 * Thread-safe. Maintains a rolling buffer of recent errors.
 */
public class ErrorCollector implements UIAppender.LogListener {
    private static final int MAX_ERRORS = 100;

    public record ErrorEntry(Instant timestamp, String logger, String message) {}

    private final List<ErrorEntry> errors = new ArrayList<>();
    private final List<Runnable> listeners = new ArrayList<>();

    @Override
    public void onLoggingEvent(ILoggingEvent event) {
        // Only collect ERROR level events
        if (event.getLevel() != Level.ERROR) {
            return;
        }
        
        addError(event.getLoggerName(), event.getFormattedMessage());
    }

    public synchronized void addError(String logger, String message) {
        errors.add(new ErrorEntry(Instant.now(), logger, message));
        if (errors.size() > MAX_ERRORS) {
            errors.remove(0);  // Remove oldest
        }
        notifyListeners();
    }

    public synchronized List<ErrorEntry> getErrors() {
        return new ArrayList<>(errors);
    }

    public synchronized int getErrorCount() {
        return errors.size();
    }

    public synchronized void clearErrors() {
        errors.clear();
        notifyListeners();
    }

    public synchronized boolean hasErrors() {
        return !errors.isEmpty();
    }

    public void addListener(Runnable listener) {
        synchronized (listeners) {
            listeners.add(listener);
        }
    }

    public void removeListener(Runnable listener) {
        synchronized (listeners) {
            listeners.remove(listener);
        }
    }

    private void notifyListeners() {
        List<Runnable> snapshot;
        synchronized (listeners) {
            snapshot = new ArrayList<>(listeners);
        }
        for (Runnable listener : snapshot) {
            try {
                listener.run();
            } catch (Exception e) {
                // Ignore listener exceptions
            }
        }
    }
}
