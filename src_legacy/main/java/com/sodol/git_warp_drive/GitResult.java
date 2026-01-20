package com.sodol.git_warp_drive;

import com.sodol.git_warp_drive.exception.GitCommandException;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * Result of a git command execution.
 */
public final class GitResult {
    
    private final int exitCode;
    private final String stdout;
    private final String stderr;
    private final Duration duration;
    private final List<String> command;
    
    public GitResult(int exitCode, String stdout, String stderr, 
                     Duration duration, List<String> command) {
        this.exitCode = exitCode;
        this.stdout = Objects.requireNonNull(stdout);
        this.stderr = Objects.requireNonNull(stderr);
        this.duration = Objects.requireNonNull(duration);
        this.command = List.copyOf(command);
    }
    
    public int exitCode() { return exitCode; }
    public String stdout() { return stdout; }
    public String stderr() { return stderr; }
    public Duration duration() { return duration; }
    public List<String> command() { return command; }
    
    public boolean isSuccess() {
        return exitCode == 0;
    }
    
    public List<String> stdoutLines() {
        if (stdout.isEmpty()) return List.of();
        return List.of(stdout.split("\\R"));
    }
    
    public List<String> stderrLines() {
        if (stderr.isEmpty()) return List.of();
        return List.of(stderr.split("\\R"));
    }
    
    public String output() {
        if (stderr.isEmpty()) return stdout;
        if (stdout.isEmpty()) return stderr;
        return stdout + "\n" + stderr;
    }
    
    public GitResult assertSuccess() {
        if (!isSuccess()) {
            throw new GitCommandException(
                "Git command failed with exit code " + exitCode,
                command, exitCode, stderr
            );
        }
        return this;
    }
    
    @Override
    public String toString() {
        return String.format("GitResult{exitCode=%d, duration=%s, stdout=%d chars, stderr=%d chars}",
            exitCode, duration, stdout.length(), stderr.length());
    }
}
