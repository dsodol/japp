package com.sodol.infra;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.AppenderBase;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Custom Logback appender that buffers all log events and routes to UI listeners.
 * 
 * This appender serves dual purposes:
 * 1. Early buffer: Captures all logs from app start (before file appender is ready)
 * 2. UI routing: Notifies listeners (LogFrame, ErrorCollector) of new events
 * 
 * The ring buffer keeps the last MAX_EVENTS events permanently. When full,
 * oldest events are dropped. This provides:
 * - History for late-attaching listeners (LogFrame opened after startup)
 * - Memory-bounded storage (won't grow indefinitely)
 * 
 * Thread-safe using CopyOnWriteArrayList for listeners and synchronized buffer access.
 */
public class UIAppender extends AppenderBase<ILoggingEvent> {

    /**
     * Listener interface for components that want to receive log events.
     */
    public interface LogListener {
        /**
         * Called when a log event is received.
         * Implementation must be thread-safe - may be called from any thread.
         * 
         * @param event The logging event (caller data already captured)
         */
        void onLoggingEvent(ILoggingEvent event);
    }

    private static final int MAX_EVENTS = 10_000;
    
    private final ArrayDeque<ILoggingEvent> buffer = new ArrayDeque<>(MAX_EVENTS);
    private final List<LogListener> listeners = new CopyOnWriteArrayList<>();
    private static UIAppender instance;

    public UIAppender() {
        // No App reference needed - ErrorCollector registers as listener
    }

    @Override
    public void start() {
        super.start();
        instance = this;
    }

    @Override
    public void stop() {
        super.stop();
        if (instance == this) {
            instance = null;
        }
    }

    @Override
    protected void append(ILoggingEvent event) {
        if (!isStarted()) {
            return;
        }

        // Capture caller data NOW while stack is available.
        // ILoggingEvent is lazy - without these calls, replayed events
        // would have wrong/missing location data.
        event.prepareForDeferredProcessing();
        event.getCallerData();

        // Add to ring buffer
        synchronized (buffer) {
            if (buffer.size() >= MAX_EVENTS) {
                buffer.removeFirst();
            }
            buffer.addLast(event);
        }

        // Notify all listeners
        for (LogListener listener : listeners) {
            try {
                listener.onLoggingEvent(event);
            } catch (Exception e) {
                // Ignore listener exceptions to prevent logging loops
            }
        }
    }

    /**
     * Flush all buffered events to another appender.
     * Used to replay early logs to file appender once it's ready.
     * 
     * @param appender Target appender (typically RollingFileAppender)
     */
    public void flushTo(Appender<ILoggingEvent> appender) {
        synchronized (buffer) {
            for (ILoggingEvent event : buffer) {
                appender.doAppend(event);
            }
        }
    }

    /**
     * Get a snapshot of all buffered events.
     * Used by LogFrame to populate history when opened.
     * 
     * @return Copy of all events in buffer (oldest first)
     */
    public List<ILoggingEvent> getEvents() {
        synchronized (buffer) {
            return new ArrayList<>(buffer);
        }
    }

    /**
     * Get current buffer size.
     */
    public int getEventCount() {
        synchronized (buffer) {
            return buffer.size();
        }
    }

    /**
     * Add a listener to receive log events.
     * Listener will receive all future events. To get history, call getEvents().
     */
    public void addListener(LogListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    /**
     * Remove a listener.
     */
    public void removeListener(LogListener listener) {
        listeners.remove(listener);
    }

    /**
     * Get the singleton instance (available after start()).
     */
    public static UIAppender getInstance() {
        return instance;
    }

    /**
     * Add a UI listener (static convenience method).
     */
    public static void addUIListener(LogListener listener) {
        if (instance != null) {
            instance.addListener(listener);
        }
    }

    /**
     * Remove a UI listener (static convenience method).
     */
    public static void removeUIListener(LogListener listener) {
        if (instance != null) {
            instance.removeListener(listener);
        }
    }
}
