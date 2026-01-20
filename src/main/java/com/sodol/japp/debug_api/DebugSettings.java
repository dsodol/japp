package com.sodol.japp.debug_api;

/**
 * Debug settings with hardcoded defaults.
 * Phase 1: No file I/O, just defaults.
 * Phase 2: Will read from data/debug_settings.json
 */
public class DebugSettings {

    public static final int DEFAULT_API_PORT = 9876;
    public static final int DEFAULT_JAVA_DEBUG_PORT = 5005;

    private int port = DEFAULT_API_PORT;
    private int javaDebugPort = DEFAULT_JAVA_DEBUG_PORT;

    public DebugSettings() {
        // Hardcoded defaults for Phase 1
    }

    public int getPort() {
        return port;
    }

    public void setPort(int port) {
        this.port = port;
    }

    public int getJavaDebugPort() {
        return javaDebugPort;
    }

    public void setJavaDebugPort(int javaDebugPort) {
        this.javaDebugPort = javaDebugPort;
    }
}
