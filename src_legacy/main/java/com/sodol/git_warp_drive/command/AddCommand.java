package com.sodol.git_warp_drive.command;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Git add command.
 */
public final class AddCommand extends GitCommand {
    
    private final List<Path> paths = new ArrayList<>();
    private boolean all;
    private boolean update;
    private boolean force;
    private boolean dryRun;
    private boolean verbose;
    
    @Override
    public String subcommand() {
        return "add";
    }
    
    /**
     * Add a specific path.
     */
    public AddCommand path(Path path) {
        this.paths.add(path);
        return this;
    }
    
    /**
     * Add all changes (new, modified, deleted).
     */
    public AddCommand all() {
        this.all = true;
        return this;
    }
    
    /**
     * Update tracked files only (no new files).
     */
    public AddCommand update() {
        this.update = true;
        return this;
    }
    
    /**
     * Allow adding ignored files.
     */
    public AddCommand force() {
        this.force = true;
        return this;
    }
    
    /**
     * Don't actually add, just show what would be added.
     */
    public AddCommand dryRun() {
        this.dryRun = true;
        return this;
    }
    
    public AddCommand verbose() {
        this.verbose = true;
        return this;
    }
    
    public List<Path> paths() { return paths; }
    public boolean isAll() { return all; }
    public boolean isUpdate() { return update; }
    public boolean isForce() { return force; }
    public boolean isDryRun() { return dryRun; }
    public boolean isVerbose() { return verbose; }
}
