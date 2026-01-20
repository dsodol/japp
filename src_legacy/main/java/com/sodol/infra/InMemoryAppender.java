package com.sodol.infra;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.AppenderBase;

import java.util.ArrayList;
import java.util.List;

/**
 * In-memory Logback appender for capturing early startup logs.
 *
 * Used to buffer log events before file logging is configured.
 * Once file logging is ready, call {@link #flushTo(Appender)} to
 * replay all buffered events to the file appender.
 *
 * This solves the chicken-and-egg problem where settings classes
 * (like AppSettingsJson) want to log, but logging configuration
 * is loaded from those same settings.
 */
public class InMemoryAppender extends AppenderBase<ILoggingEvent> {

    private final List<ILoggingEvent> buffer = new ArrayList<>();

    @Override
    protected void append(ILoggingEvent event) {
        // ILoggingEvent is lazy - caller info, MDC, etc. aren't captured
        // until explicitly requested. Without these calls, replayed events
        // would have wrong/missing location data.
        event.prepareForDeferredProcessing();
        // Force capture of caller data (class, method, line) while stack is available
        event.getCallerData();

        synchronized (buffer) {
            buffer.add(event);
        }
    }

    /**
     * Flush all buffered events to the target appender, then clear the buffer.
     *
     * @param target The appender to receive buffered events (typically file appender)
     */
    public void flushTo(Appender<ILoggingEvent> target) {
        synchronized (buffer) {
            for (ILoggingEvent event : buffer) {
                target.doAppend(event);
            }
            buffer.clear();
        }
    }

    /**
     * Get a defensive copy of the buffer contents.
     * Useful for debugging or crash dumps.
     */
    public List<ILoggingEvent> getBuffer() {
        synchronized (buffer) {
            return new ArrayList<>(buffer);
        }
    }

    /**
     * Get the current number of buffered events.
     */
    public int size() {
        synchronized (buffer) {
            return buffer.size();
        }
    }
}
