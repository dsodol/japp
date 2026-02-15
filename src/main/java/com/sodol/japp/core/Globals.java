package com.sodol.japp.core;

import java.time.format.DateTimeFormatter;

public class Globals {
    // note 7080 is seafile port
    // demo mcp default port is 8079
    // redaktor mcp default port is 8081
    public static final String MAYAK_SECRET_DEFAULT = "mayak-secret-change-me";

    public static final int MAYAK_PORT_DEFAULT = 8080;
    public static final String MAYAK_INTERNAL_URL_DEFAULT = "http://192.168.1.55";
    public static final String MAYAK_EXTERNAL_URL_DEFAULT = "https://sodol.org";
    public static final String MCP_CLIENT_ID_DEFAULT = "ds";
    public static final String MCP_CLIENT_SECRET_DEFAULT = "sdfhgdgfhdf";


    // Standard timestamp format for database storage (local time, no timezone)
    public static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    // Filename-safe timestamp format (underscores only)
    public static final DateTimeFormatter FILENAME_TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy_MM_dd_HH_mm_ss");

    public static App app;

    public static App getApp() {
        return app;
    }
}
