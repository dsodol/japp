package com.sodol.git_warp_drive.command;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Git reset command.
 */
public final class ResetCommand extends GitCommand {
    
    public enum Mode {
        SOFT, MIXED, HARD, MERGE, KEEP
    }
    
    private String ref;
    private Mode mode;
    private final List<Path> paths = new ArrayList<>();
    private boolean quiet;
    
    @Override
    public String subcommand() {
        return "reset";
    }
    
    /**
     * Reset to the specified commit.
     */
    public ResetCommand ref(String ref) {
        this.ref = ref;
        return this;
    }
    
    /**
     * Soft reset (keep index and working tree).
     */
    public ResetCommand soft() {
        this.mode = Mode.SOFT;
        return this;
    }
    
    /**
     * Mixed reset (keep working tree, reset index).
     */
    public ResetCommand mixed() {
        this.mode = Mode.MIXED;
        return this;
    }
    
    /**
     * Hard reset (discard all changes).
     */
    public ResetCommand hard() {
        this.mode = Mode.HARD;
        return this;
    }
    
    /**
     * Merge reset.
     */
    public ResetCommand merge() {
        this.mode = Mode.MERGE;
        return this;
    }
    
    /**
     * Keep reset.
     */
    public ResetCommand keep() {
        this.mode = Mode.KEEP;
        return this;
    }
    
    /**
     * Reset specific paths.
     */
    public ResetCommand path(Path path) {
        this.paths.add(path);
        return this;
    }
    
    public ResetCommand quiet() {
        this.quiet = true;
        return this;
    }
    
    public String ref() { return ref; }
    public Mode mode() { return mode; }
    public List<Path> paths() { return paths; }
    public boolean isQuiet() { return quiet; }
}
