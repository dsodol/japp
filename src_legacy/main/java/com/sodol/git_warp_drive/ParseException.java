package com.sodol.git_warp_drive;

/**
 * Thrown when a git command string cannot be parsed into a typed command.
 */
public class ParseException extends Exception {

    public ParseException(String message) {
        super(message);
    }

    public ParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
