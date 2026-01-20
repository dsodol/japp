package com.sodol.dscw.subapps.defaultsubapp;

import ch.qos.logback.classic.Level;

/**
 * Log level enum for settings persistence.
 * Maps to logback Level class.
 */
public enum LogLevel {
    TRACE(Level.TRACE),
    DEBUG(Level.DEBUG),
    INFO(Level.INFO),
    WARN(Level.WARN),
    ERROR(Level.ERROR),
    OFF(Level.OFF);

    private final Level logbackLevel;

    LogLevel(Level logbackLevel) {
        this.logbackLevel = logbackLevel;
    }

    public Level toLogback() {
        return logbackLevel;
    }

    public static LogLevel fromLogback(Level level) {
        for (LogLevel ll : values()) {
            if (ll.logbackLevel.equals(level)) {
                return ll;
            }
        }
        return DEBUG;  // fallback
    }
}
