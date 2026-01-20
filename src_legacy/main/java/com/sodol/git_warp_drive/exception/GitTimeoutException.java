package com.sodol.git_warp_drive.exception;

import java.time.Duration;
import java.util.List;

public class GitTimeoutException extends GitException {
    private final List<String> command;
    private final Duration timeout;
    
    public GitTimeoutException(String message, List<String> command, Duration timeout, Throwable cause) {
        super(message, cause);
        this.command = List.copyOf(command);
        this.timeout = timeout;
    }
    
    public List<String> command() { return command; }
    public Duration timeout() { return timeout; }
}
