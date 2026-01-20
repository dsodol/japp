package com.sodol.infra;

/**
 * Thrown when a path operation attempts to escape sandbox boundaries.
 *
 * This exception indicates a security violation: the requested path resolved
 * to a location outside the allowed file root. Common causes include:
 * - Path traversal attempts (../../etc/passwd)
 * - Symbolic links pointing outside the sandbox
 * - Invalid or unknown root alias
 *
 * The exception message is designed to be shown to MCP clients, providing
 * guidance on valid path formats and available roots.
 */
public class SandboxViolationException extends Exception {

    public SandboxViolationException(String message) {
        super(message);
    }

    public SandboxViolationException(String message, Throwable cause) {
        super(message, cause);
    }
}
