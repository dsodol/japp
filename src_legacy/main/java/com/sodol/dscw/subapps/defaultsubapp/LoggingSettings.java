package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;
import com.sodol.infra.AppLogger;

import ch.qos.logback.classic.Level;

/**
 * Logging configuration settings stored in JSON.
 *
 * <p>This class is loaded early during bootstrap (before SQLite) via
 * {@link com.sodol.dscw.settings2.AppSettingsJson} to solve the chicken-and-egg
 * problem: logging must be configured before the database is initialized,
 * so we can debug database issues.
 *
 * <p>Previously these fields were in {@link DefaultSubappSettings} (SQLite-backed),
 * but that created a bootstrap dependency cycle.
 *
 * @see ClassLogLevelsSettings Per-class log level overrides (also JSON-backed)
 */
public class LoggingSettings implements DS_SingleRowSettings {

    @DS_ORM protected AppLogger.LoggingMode loggingMode = AppLogger.LoggingMode.APP;
    @DS_ORM protected AppLogger.LogDetailLevel loggingDetail = AppLogger.LogDetailLevel.LINE;
    @DS_ORM protected String appLogLevel = "TRACE";

    public AppLogger.LoggingMode getLoggingMode() {
        return loggingMode;
    }

    public void setLoggingMode(AppLogger.LoggingMode mode) {
        this.loggingMode = mode;
    }

    public AppLogger.LogDetailLevel getLoggingDetail() {
        return loggingDetail;
    }

    public void setLoggingDetail(AppLogger.LogDetailLevel detail) {
        this.loggingDetail = detail;
    }

    public Level getAppLogLevel() {
        return Level.valueOf(appLogLevel);
    }

    public void setAppLogLevel(Level level) {
        this.appLogLevel = level.toString();
    }

    public String getAppLogLevelString() {
        return appLogLevel;
    }

    public void setAppLogLevelString(String level) {
        this.appLogLevel = level;
    }
}
