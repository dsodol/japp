package com.sodol.git_warp_drive.exception;

import java.util.List;

public class GitExecutionException extends GitException {
    private final List<String> command;
    
    public GitExecutionException(String message, List<String> command, Throwable cause) {
        super(message, cause);
        this.command = List.copyOf(command);
    }
    
    public List<String> command() { return command; }
}
