package com.sodol.japp.core;

import java.time.format.DateTimeFormatter;

public class Globals {
    // demo mcp default port is 8079
    public static final String MAYAK_URL_DEFAULT = "http://192.168.1.17:8080";
    public static final String MAYAK_SECRET_DEFAULT = "mayak-secret-change-me";

    // Standard timestamp format for database storage (local time, no timezone)
    public static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    static App app;

    public static App getApp() {
        return app;
    }
}
