package com.sodol.infra;

import ch.qos.logback.classic.Level;

import java.time.Instant;

/**
 * Structured log record for in-memory storage.
 * Used by LogFrame to store and filter log messages.
 */
public record LogRecord(
    Instant timestamp,
    Level level,
    String className,     // Full class path (e.g., com.sodol.dscw.LogFrame)
    String methodName,
    int lineNumber,
    String message,
    String throwable      // Exception stack trace (null if none)
) {
    /**
     * Estimate memory usage of this record in bytes.
     * Rough estimate: object overhead + fixed fields + string content.
     */
    public long estimatedBytes() {
        // Object overhead (~16 bytes) + Instant (16) + Level ref (8) + int (4) + 4 string refs (32)
        long fixed = 76;
        // String content: each char is 2 bytes, plus string object overhead (~40 bytes each)
        long classBytes = className != null ? 40 + className.length() * 2L : 0;
        long methodBytes = methodName != null ? 40 + methodName.length() * 2L : 0;
        long messageBytes = message != null ? 40 + message.length() * 2L : 0;
        long throwableBytes = throwable != null ? 40 + throwable.length() * 2L : 0;
        return fixed + classBytes + methodBytes + messageBytes + throwableBytes;
    }

    /**
     * Get the simple class name (last part after the last dot).
     */
    public String simpleClassName() {
        if (className == null) return "";
        int dot = className.lastIndexOf('.');
        return dot >= 0 ? className.substring(dot + 1) : className;
    }

    /**
     * Format the record for display based on visibility settings.
     *
     * @param showTimestamp include timestamp
     * @param showLevel     include level
     * @param showClass     include class name
     * @param showMethod    include method name
     * @param showLine      include line number
     * @param useFullClass  use full class path vs simple name
     * @return formatted log line
     */
    public String format(boolean showTimestamp, boolean showLevel, boolean showClass,
                         boolean showMethod, boolean showLine, boolean useFullClass) {
        StringBuilder sb = new StringBuilder();

        if (showTimestamp) {
            // Format: yyyy-MM-dd HH:mm:ss.SSS
            java.time.ZonedDateTime zdt = timestamp.atZone(java.time.ZoneId.systemDefault());
            sb.append(String.format("[%04d-%02d-%02d %02d:%02d:%02d.%03d]",
                zdt.getYear(), zdt.getMonthValue(), zdt.getDayOfMonth(),
                zdt.getHour(), zdt.getMinute(), zdt.getSecond(),
                zdt.getNano() / 1_000_000));
        }

        if (showLevel) {
            if (sb.length() > 0) sb.append(" ");
            sb.append("[").append(level.toString()).append("]");
        }

        if (showClass || showMethod || showLine) {
            if (sb.length() > 0) sb.append(" ");
            sb.append("[");

            if (showClass) {
                sb.append(useFullClass ? className : simpleClassName());
            }

            if (showMethod && methodName != null && !methodName.isEmpty()) {
                if (showClass) sb.append(".");
                sb.append(methodName);
            }

            if (showLine && lineNumber > 0) {
                sb.append(":").append(lineNumber);
            }

            sb.append("]");
        }

        if (sb.length() > 0) sb.append(" ");
        sb.append(message);

        // Append exception stack trace if present
        if (throwable != null && !throwable.isEmpty()) {
            sb.append("\n").append(throwable);
        }

        return sb.toString();
    }

    /**
     * Check if this record matches the given class filter pattern.
     * Case-insensitive substring match on the full class name.
     *
     * @param pattern filter pattern (empty or null matches everything)
     * @return true if matches
     */
    public boolean matchesClassFilter(String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return true;
        }
        if (className == null) {
            return false;
        }
        return className.toLowerCase().contains(pattern.toLowerCase());
    }

    /**
     * Check if this record's level is at or above the given threshold.
     *
     * @param threshold minimum level to show
     * @return true if level >= threshold
     */
    public boolean meetsLevelThreshold(Level threshold) {
        if (threshold == null) {
            return true;
        }
        return level.isGreaterOrEqual(threshold);
    }
}
