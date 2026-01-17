package com.sodol.infra;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.StackTraceElementProxy;
import ch.qos.logback.core.AppenderBase;
import com.sodol.japp.core.App;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Custom Logback appender that routes log events to UI listeners.
 * Thread-safe using CopyOnWriteArrayList for listeners.
 *
 * Supports two listener modes:
 * - Legacy: onLogMessage(String, Level) for formatted string output
 * - Structured: onLogRecord(LogRecord) for in-memory filtering and display
 */
public class UIAppender extends AppenderBase<ILoggingEvent> {

    /**
     * Listener interface for UI components that want to receive log events.
     */
    public interface LogListener {
        /**
         * Called when a log message is received (legacy method, kept for compatibility).
         * @param formattedMessage The formatted log message
         */
/*
        default void onLogMessage(String formattedMessage) {
            // Default no-op, override if needed
        }
*/

        /**
         * Called when a log message is received, with log level for styling.
         * Default implementation calls the legacy method.
         *
         * @param formattedMessage The formatted log message
         * @param level The log level (ERROR, WARN, INFO, DEBUG, TRACE)
         */
/*
        default void onLogMessage(String formattedMessage, Level level) {
            onLogMessage(formattedMessage);
        }
*/

        /**
         * Called when a structured log record is received.
         * This is the preferred method for new listeners that want to filter/format logs.
         *
         * @param record The structured log record
         */
        default void onLogRecord(LogRecord record) {
            // Default no-op, override to receive structured records
        }
    }

    protected final App app;
    private static UIAppender instance;
    private final List<LogListener> listeners = new CopyOnWriteArrayList<>();
    private final List<LogRecord> earlyRecordBuffer = new ArrayList<>();
    private PatternLayoutEncoder encoder;

    public UIAppender(App app) {
        this.app = app;
    }

    public App getApp() {
        return app;
    }

    /**
     * Set the encoder for formatting log messages.
     */
    public void setEncoder(PatternLayoutEncoder encoder) {
        this.encoder = encoder;
    }

    /**
     * Add a listener to receive log events.
     * If this is the first listener, replays any buffered early startup records.
     */
    public void addListener(LogListener listener) {
        if (listener == null || listeners.contains(listener)) {
            return;
        }

        boolean wasEmpty = listeners.isEmpty();
        listeners.add(listener);

        // First listener — replay buffered early records
        if (wasEmpty) {
            synchronized (earlyRecordBuffer) {
                for (LogRecord record : earlyRecordBuffer) {
                    try {
                        listener.onLogRecord(record);
                    } catch (Exception e) {
                        // Ignore
                    }
                }
                earlyRecordBuffer.clear();
            }
        }
    }

    /**
     * Remove a listener.
     */
    public void removeListener(LogListener listener) {
        listeners.remove(listener);
    }

    @Override
    public void start() {
        super.start();
        instance = this;
    }

    /**
     * Add a UI listener to receive log events (static access).
     */
    public static void addUIListener(LogListener listener) {
        if (instance != null) {
            instance.addListener(listener);
        }
    }

    /**
     * Remove a UI listener (static access).
     */
    public static void removeUIListener(LogListener listener) {
        if (instance != null) {
            instance.removeListener(listener);
        }
    }

    @Override
    protected void append(ILoggingEvent event) {
        if (!isStarted()) {
            return;
        }

        // Create structured LogRecord from the event
        LogRecord record = createLogRecord(event);

        // Feed ERROR events to ErrorCollector for alert system
        if (event.getLevel() == Level.ERROR) {
            ErrorCollector collector = this.getApp().getErrorCollector();
            if (collector != null) {
                collector.addError(event.getLoggerName(), event.getFormattedMessage());
            }
        }

        // Buffer if no listeners yet (early startup messages)
        if (listeners.isEmpty()) {
            synchronized (earlyRecordBuffer) {
                earlyRecordBuffer.add(record);
            }
            return;
        }

        // Format message for legacy listeners (only if encoder available)
        String formattedMessage = null;
        if (encoder != null) {
            byte[] encoded = encoder.encode(event);
            formattedMessage = new String(encoded);
        }

        // Notify all listeners
        Level level = event.getLevel();
        for (LogListener listener : listeners) {
            try {
                // Send structured record
                listener.onLogRecord(record);

                // Send formatted message for legacy compatibility
/*
                if (formattedMessage != null) {
                    listener.onLogMessage(formattedMessage, level);
                }
*/
            } catch (Exception e) {
                // Ignore listener exceptions to prevent logging loops
            }
        }
    }

    /**
     * Create a LogRecord from a Logback event.
     */
    private LogRecord createLogRecord(ILoggingEvent event) {
        // Extract caller info
        StackTraceElement[] callerData = event.getCallerData();
        String className = "";
        String methodName = "";
        int lineNumber = 0;

        if (callerData != null && callerData.length > 0) {
            StackTraceElement caller = callerData[0];
            className = caller.getClassName();
            methodName = caller.getMethodName();
            lineNumber = caller.getLineNumber();
        }

        // Extract throwable if present
        String throwableStr = formatThrowable(event.getThrowableProxy());

        return new LogRecord(
            Instant.ofEpochMilli(event.getTimeStamp()),
            event.getLevel(),
            className,
            methodName,
            lineNumber,
            event.getFormattedMessage(),
            throwableStr
        );
    }

    /**
     * Format a throwable proxy to a string with stack trace.
     * Returns null if no throwable.
     */
    private String formatThrowable(IThrowableProxy throwableProxy) {
        if (throwableProxy == null) {
            return null;
        }

        StringBuilder sb = new StringBuilder();
        formatThrowableRecursive(sb, throwableProxy, "");
        return sb.toString();
    }

    /**
     * Recursively format throwable and its causes.
     */
    private void formatThrowableRecursive(StringBuilder sb, IThrowableProxy proxy, String prefix) {
        // Exception class and message
        sb.append(prefix).append(proxy.getClassName());
        if (proxy.getMessage() != null) {
            sb.append(": ").append(proxy.getMessage());
        }
        sb.append("\n");

        // Stack trace
        StackTraceElementProxy[] stackTrace = proxy.getStackTraceElementProxyArray();
        if (stackTrace != null) {
            for (StackTraceElementProxy step : stackTrace) {
                sb.append(prefix).append("\tat ").append(step.getSTEAsString()).append("\n");
            }
        }

        // Suppressed exceptions
        IThrowableProxy[] suppressed = proxy.getSuppressed();
        if (suppressed != null) {
            for (IThrowableProxy sup : suppressed) {
                sb.append(prefix).append("Suppressed: ");
                formatThrowableRecursive(sb, sup, prefix + "\t");
            }
        }

        // Cause
        IThrowableProxy cause = proxy.getCause();
        if (cause != null) {
            sb.append(prefix).append("Caused by: ");
            formatThrowableRecursive(sb, cause, prefix);
        }
    }
}
