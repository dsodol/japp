package com.sodol.japp.core;

import ch.qos.logback.classic.Level;

public enum DS_LoggingLevel {
    DEFAULT, TRACE, DEBUG, INFO, WARN, ERROR;

    public Level toLogbackLevel() {
        return switch (this) {

            case INFO -> Level.INFO;
            case ERROR -> Level.ERROR;
            case WARN -> Level.WARN;
            case TRACE -> Level.TRACE;
            case DEBUG -> Level.DEBUG;

            default -> Level.TRACE;
        };
    }

}
