package com.sodol.git_warp_drive.command;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Git checkout command.
 */
public final class CheckoutCommand extends GitCommand {
    
    private String ref;  // Branch, tag, or commit
    private boolean create;
    private boolean force;
    private boolean detach;
    private boolean track;
    private boolean noTrack;
    private boolean merge;
    private boolean ours;
    private boolean theirs;
    private final List<Path> paths = new ArrayList<>();
    private boolean quiet;
    
    @Override
    public String subcommand() {
        return "checkout";
    }
    
    /**
     * Checkout a branch, tag, or commit.
     */
    public CheckoutCommand ref(String ref) {
        this.ref = ref;
        return this;
    }
    
    /**
     * Create a new branch at the ref.
     */
    public CheckoutCommand create() {
        this.create = true;
        return this;
    }
    
    /**
     * Create or reset a branch.
     */
    public CheckoutCommand force() {
        this.force = true;
        return this;
    }
    
    /**
     * Detach HEAD at the ref.
     */
    public CheckoutCommand detach() {
        this.detach = true;
        return this;
    }
    
    /**
     * Set up tracking for new branch.
     */
    public CheckoutCommand track() {
        this.track = true;
        return this;
    }
    
    /**
     * Don't set up tracking.
     */
    public CheckoutCommand noTrack() {
        this.noTrack = true;
        return this;
    }
    
    /**
     * Merge local changes when switching.
     */
    public CheckoutCommand merge() {
        this.merge = true;
        return this;
    }
    
    /**
     * Checkout our version during conflict.
     */
    public CheckoutCommand ours() {
        this.ours = true;
        return this;
    }
    
    /**
     * Checkout their version during conflict.
     */
    public CheckoutCommand theirs() {
        this.theirs = true;
        return this;
    }
    
    /**
     * Checkout specific paths.
     */
    public CheckoutCommand path(Path path) {
        this.paths.add(path);
        return this;
    }
    
    public CheckoutCommand quiet() {
        this.quiet = true;
        return this;
    }
    
    public String ref() { return ref; }
    public boolean isCreate() { return create; }
    public boolean isForce() { return force; }
    public boolean isDetach() { return detach; }
    public boolean isTrack() { return track; }
    public boolean isNoTrack() { return noTrack; }
    public boolean isMerge() { return merge; }
    public boolean isOurs() { return ours; }
    public boolean isTheirs() { return theirs; }
    public List<Path> paths() { return paths; }
    public boolean isQuiet() { return quiet; }
}
