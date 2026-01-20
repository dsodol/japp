package com.sodol.git_warp_drive.command;

import java.nio.file.Path;

/**
 * Git submodule command.
 * 
 * <p>The {@code url} field is validated against repository policy.
 * The {@code path} field is validated against path SandboxRegistry.
 */
public final class SubmoduleCommand extends GitCommand {
    
    public enum Action {
        ADD, INIT, UPDATE, STATUS, SYNC, DEINIT
    }
    
    private Action action;
    
    // URL - validated against policy
    private String url;
    
    // Path - validated against SandboxRegistry
    private Path path;
    
    private String branch;
    private boolean recursive;
    private boolean remote;
    private boolean force;
    private Integer depth;
    private boolean quiet;
    
    @Override
    public String subcommand() {
        return "submodule";
    }
    
    /**
     * Add a new submodule.
     */
    public SubmoduleCommand add(String url, Path path) {
        this.action = Action.ADD;
        this.url = url;
        this.path = path;
        return this;
    }
    
    /**
     * Add a new submodule (path derived from URL).
     */
    public SubmoduleCommand add(String url) {
        this.action = Action.ADD;
        this.url = url;
        return this;
    }
    
    /**
     * Initialize submodules.
     */
    public SubmoduleCommand init() {
        this.action = Action.INIT;
        return this;
    }
    
    /**
     * Update submodules.
     */
    public SubmoduleCommand update() {
        this.action = Action.UPDATE;
        return this;
    }
    
    /**
     * Show status of submodules.
     */
    public SubmoduleCommand status() {
        this.action = Action.STATUS;
        return this;
    }
    
    /**
     * Sync submodule URLs.
     */
    public SubmoduleCommand sync() {
        this.action = Action.SYNC;
        return this;
    }
    
    /**
     * Deinitialize a submodule.
     */
    public SubmoduleCommand deinit(Path path) {
        this.action = Action.DEINIT;
        this.path = path;
        return this;
    }
    
    public SubmoduleCommand branch(String branch) {
        this.branch = branch;
        return this;
    }
    
    public SubmoduleCommand recursive() {
        this.recursive = true;
        return this;
    }
    
    public SubmoduleCommand remote() {
        this.remote = true;
        return this;
    }
    
    public SubmoduleCommand force() {
        this.force = true;
        return this;
    }
    
    public SubmoduleCommand depth(int depth) {
        this.depth = depth;
        return this;
    }
    
    public SubmoduleCommand quiet() {
        this.quiet = true;
        return this;
    }
    
    public Action action() { return action; }
    public String url() { return url; }
    public Path path() { return path; }
    public String branch() { return branch; }
    public boolean isRecursive() { return recursive; }
    public boolean hasRemote() { return remote; }
    public boolean isForce() { return force; }
    public Integer depth() { return depth; }
    public boolean isQuiet() { return quiet; }
}
