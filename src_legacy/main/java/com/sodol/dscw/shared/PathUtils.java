package com.sodol.dscw.shared;

import org.eclipse.swt.graphics.GC;

import java.nio.file.Path;

/**
 * Utility methods for path display and manipulation.
 * Used for tab titles, path fields, and other UI elements showing file paths.
 */
public final class PathUtils {

    private PathUtils() {
        // Utility class
    }

    /**
     * Get a short display name for a tab title.
     * Returns the last 1-2 path segments for context.
     *
     * Examples:
     *   C:/Users/denis/project/2026/dscw -> "2026/dscw"
     *   C:/myproject -> "myproject"
     *   C:/ -> "C:/"
     *
     * @param path The path to get a display name for
     * @return A short display name suitable for a tab title
     */
    public static String getTabTitle(Path path) {
        if (path == null) {
            return "";
        }

        int nameCount = path.getNameCount();
        if (nameCount == 0) {
            // Root path like C:/
            return path.toString();
        }
        if (nameCount == 1) {
            // Single segment
            return path.getFileName().toString();
        }

        // Return "parent/name" for context
        return path.getName(nameCount - 2) + "/" + path.getFileName();
    }

    /**
     * Truncate a path from the start to fit within a given pixel width.
     * Keeps the end of the path visible (most important part).
     *
     * @param path The path to truncate
     * @param gc Graphics context for measuring text width
     * @param maxWidth Maximum width in pixels
     * @return Truncated path string, e.g., "...ject/2026/dscw"
     */
    public static String truncatePathForDisplay(Path path, GC gc, int maxWidth) {
        if (path == null || gc == null || maxWidth <= 0) {
            return path != null ? path.toString() : "";
        }

        String fullPath = path.toString();
        int fullWidth = gc.textExtent(fullPath).x;

        if (fullWidth <= maxWidth) {
            return fullPath;
        }

        String ellipsis = "...";
        String truncated = fullPath;

        // Remove characters from the start until it fits
        while (gc.textExtent(ellipsis + truncated).x > maxWidth && truncated.length() > 1) {
            truncated = truncated.substring(1);
        }

        return ellipsis + truncated;
    }

    /**
     * Truncate a path string from the start to fit within a given pixel width.
     *
     * @param pathStr The path string to truncate
     * @param gc Graphics context for measuring text width
     * @param maxWidth Maximum width in pixels
     * @return Truncated path string
     */
    public static String truncatePathForDisplay(String pathStr, GC gc, int maxWidth) {
        if (pathStr == null || gc == null || maxWidth <= 0) {
            return pathStr != null ? pathStr : "";
        }

        int fullWidth = gc.textExtent(pathStr).x;

        if (fullWidth <= maxWidth) {
            return pathStr;
        }

        String ellipsis = "...";
        String truncated = pathStr;

        while (gc.textExtent(ellipsis + truncated).x > maxWidth && truncated.length() > 1) {
            truncated = truncated.substring(1);
        }

        return ellipsis + truncated;
    }

    /**
     * Get just the final component (file or folder name) of a path.
     *
     * @param path The path
     * @return The final component, or the full path if it's a root
     */
    public static String getFileName(Path path) {
        if (path == null) {
            return "";
        }
        Path fileName = path.getFileName();
        return fileName != null ? fileName.toString() : path.toString();
    }
}
