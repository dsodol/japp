package com.sodol.japp.core;

import java.io.IOException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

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

    // =========================================================================
    // Editor-protected files: paths a TinyMCE editor has claimed (read-only or
    // user mode). The MCP write_file/edit tools reject writes to these so Claude
    // cannot clobber a document the user is editing. Keyed by canonical real path
    // (case-insensitive) so the editor and the tools agree no matter how the path
    // was spelled. Thread-safe: written from the SWT thread, read from MCP threads.
    // =========================================================================

    private static final Set<String> PROTECTED_FILES = ConcurrentHashMap.newKeySet();

    public static void protectFile(Path path) {
        if (path != null) PROTECTED_FILES.add(canonicalKey(path));
    }

    public static void unprotectFile(Path path) {
        if (path != null) PROTECTED_FILES.remove(canonicalKey(path));
    }

    public static boolean isFileProtected(Path path) {
        return path != null && PROTECTED_FILES.contains(canonicalKey(path));
    }

    /**
     * Canonical, case-insensitive key. Uses the same {@code toRealPath(NOFOLLOW)} as the
     * sandbox registry; falls back to a normalized absolute path for files that don't exist yet.
     */
    private static String canonicalKey(Path path) {
        try {
            return path.toRealPath(LinkOption.NOFOLLOW_LINKS).toString().toLowerCase();
        } catch (IOException e) {
            return path.toAbsolutePath().normalize().toString().toLowerCase();
        }
    }
}
