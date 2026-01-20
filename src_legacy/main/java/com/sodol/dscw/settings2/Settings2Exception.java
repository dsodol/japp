package com.sodol.dscw.settings2;

/**
 * Exception thrown when settings operations fail.
 *
 * <p>Thrown by {@link AppSettings2} when:
 * <ul>
 *   <li>Database not initialized (call {@code init()} first)</li>
 *   <li>Database cannot be created, read, or written</li>
 * </ul>
 *
 * <p>This is an unchecked exception — callers are not forced to catch it.
 * If the settings database fails, the app should typically crash.
 */
public class Settings2Exception extends RuntimeException {

    public Settings2Exception(String message) {
        super(message);
    }

    public Settings2Exception(String message, Throwable cause) {
        super(message, cause);
    }
}
