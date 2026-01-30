package com.sodol.japp.subapps.default_subapp;

import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * A single display row in the log table.
 * One ILoggingEvent may produce multiple display rows (multi-line messages, stack traces).
 * Primary row shows time/level/source; continuation rows show only the message line.
 */
class LogDisplayRow {

    private final ILoggingEvent event;
    private final String messageLine;
    private final boolean primary;

    LogDisplayRow(ILoggingEvent event, String messageLine, boolean primary) {
        this.event = event;
        this.messageLine = messageLine;
        this.primary = primary;
    }

    ILoggingEvent getEvent() {
        return event;
    }

    String getMessageLine() {
        return messageLine;
    }

    boolean isPrimary() {
        return primary;
    }
}
