package com.sodol.git_warp_drive.command;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Base class for all git commands.
 * 
 * <p>Each subclass defines typed fields for its parameters.
 * The executor reads these fields directly - no string parsing needed.
 */
public abstract class GitCommand {
    
    private Path workingDirectory;
    private String workingDirectoryRaw;
    private Duration timeout;
    
    /**
     * Set the working directory for the command.
     */
    @SuppressWarnings("unchecked")
    public <T extends GitCommand> T workingDirectory(Path dir) {
        this.workingDirectory = dir;
        return (T) this;
    }

    @SuppressWarnings("unchecked")
    public <T extends GitCommand> T workingDirectoryRaw(String dir) {
        this.workingDirectoryRaw = dir;
        this.workingDirectory = Path.of(dir);
        return (T) this;
    }
    
    /**
     * Set the timeout for the command.
     */
    @SuppressWarnings("unchecked")
    public <T extends GitCommand> T timeout(Duration timeout) {
        this.timeout = timeout;
        return (T) this;
    }
    
    public Path workingDirectory() { return workingDirectory; }
    public String workingDirectoryRaw() { return workingDirectoryRaw; }
    public Duration timeout() { return timeout; }
    
    /**
     * The git subcommand name (e.g., "clone", "push", "commit").
     */
    public abstract String subcommand();

    /**
     * Whether this command only reads repository state (no writes).
     * Read-only commands can have their execution logging suppressed by callers
     * that run them frequently (e.g. a status poll). Default: false.
     */
    public boolean isReadOnly() {
        return false;
    }
}
