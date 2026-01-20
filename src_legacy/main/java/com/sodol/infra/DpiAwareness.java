package com.sodol.infra;

import com.sun.jna.Native;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;

/**
 * Queries and logs Windows DPI awareness settings.
 * Used to diagnose WebView2 data folder sharing issues.
 */
public class DpiAwareness {

    // PROCESS_DPI_AWARENESS values
    public static final int PROCESS_DPI_UNAWARE = 0;
    public static final int PROCESS_SYSTEM_DPI_AWARE = 1;
    public static final int PROCESS_PER_MONITOR_DPI_AWARE = 2;

    /**
     * Shcore.dll interface for querying DPI awareness (Windows 8.1+)
     */
    public interface Shcore extends StdCallLibrary {
        Shcore INSTANCE = Native.load("shcore", Shcore.class, W32APIOptions.DEFAULT_OPTIONS);

        /**
         * Gets the DPI awareness of a process.
         * @param processHandle Process handle (0 for current process)
         * @param value Output - receives PROCESS_DPI_AWARENESS value
         * @return HRESULT - S_OK (0) on success
         */
        int GetProcessDpiAwareness(long processHandle, int[] value);
    }

    /**
     * Get the current process DPI awareness as a descriptive string.
     * @return String like "PROCESS_PER_MONITOR_DPI_AWARE (2)" or "UNKNOWN"
     */
    public static String getCurrentDpiAwareness() {
        if (!System.getProperty("os.name", "").toLowerCase().contains("windows")) {
            return "N/A (not Windows)";
        }

        try {
            int[] awareness = new int[1];
            int hr = Shcore.INSTANCE.GetProcessDpiAwareness(0, awareness);
            if (hr == 0) {
                return switch (awareness[0]) {
                    case 0 -> "PROCESS_DPI_UNAWARE (0)";
                    case 1 -> "PROCESS_SYSTEM_DPI_AWARE (1)";
                    case 2 -> "PROCESS_PER_MONITOR_DPI_AWARE (2)";
                    default -> "UNKNOWN (" + awareness[0] + ")";
                };
            } else {
                return "Query failed: 0x" + Integer.toHexString(hr);
            }
        } catch (Throwable t) {
            return "Query error: " + t.getMessage();
        }
    }
}
