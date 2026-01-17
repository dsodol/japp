package com.sodol.git_warp_drive.exception;

import java.util.List;

public class GitCommandException extends GitException {
    private final List<String> command;
    private final int exitCode;
    private final String stderr;
    
    public GitCommandException(String message, List<String> command, int exitCode, String stderr) {
        super(message);
        this.command = List.copyOf(command);
        this.exitCode = exitCode;
        this.stderr = stderr;
    }
    
    public List<String> command() { return command; }
    public int exitCode() { return exitCode; }
    public String stderr() { return stderr; }
    
    @Override
    public String getMessage() {
        return super.getMessage() + 
               "\nCommand: " + String.join(" ", command) +
               "\nExit code: " + exitCode +
               (stderr.isEmpty() ? "" : "\nStderr: " + stderr);
    }
}
