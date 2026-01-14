package com.sodol.japp.core.cfg;

/**
 * Exception thrown when configuration operations fail.
 *
 * <p>Thrown by {@link AppCfgJson} when:
 * <ul>
 *   <li>Not initialized (call {@code init()} first)</li>
 *   <li>JSON file cannot be created, read, or written</li>
 * </ul>
 *
 * <p>This is an unchecked exception — callers are not forced to catch it.
 * If configuration persistence fails, the app should typically crash.
 */
public class CfgException extends RuntimeException {

    public CfgException(String message) {
        super(message);
    }

    public CfgException(String message, Throwable cause) {
        super(message, cause);
    }
}
