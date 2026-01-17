package com.sodol.git_warp_drive.command;

/**
 * Git pull command.
 */
public final class PullCommand extends GitCommand {
    
    // URL or remote name - validated against policy
    private String remote;
    
    private String branch;
    private boolean rebase;
    private boolean noRebase;
    private boolean ff;
    private boolean noFf;
    private boolean ffOnly;
    private boolean quiet;
    private boolean verbose;
    
    @Override
    public String subcommand() {
        return "pull";
    }
    
    /**
     * The remote repository (URL or remote name).
     */
    public PullCommand remote(String remote) {
        this.remote = remote;
        return this;
    }
    
    /**
     * The branch to pull.
     */
    public PullCommand branch(String branch) {
        this.branch = branch;
        return this;
    }
    
    /**
     * Rebase instead of merge.
     */
    public PullCommand rebase() {
        this.rebase = true;
        return this;
    }
    
    /**
     * Do not rebase (merge only).
     */
    public PullCommand noRebase() {
        this.noRebase = true;
        return this;
    }
    
    /**
     * Allow fast-forward merges.
     */
    public PullCommand ff() {
        this.ff = true;
        return this;
    }
    
    /**
     * Create a merge commit even for fast-forward.
     */
    public PullCommand noFf() {
        this.noFf = true;
        return this;
    }
    
    /**
     * Only allow fast-forward merges.
     */
    public PullCommand ffOnly() {
        this.ffOnly = true;
        return this;
    }
    
    public PullCommand quiet() {
        this.quiet = true;
        return this;
    }
    
    public PullCommand verbose() {
        this.verbose = true;
        return this;
    }
    
    public String remote() { return remote; }
    public String branch() { return branch; }
    public boolean isRebase() { return rebase; }
    public boolean isNoRebase() { return noRebase; }
    public boolean isFf() { return ff; }
    public boolean isNoFf() { return noFf; }
    public boolean isFfOnly() { return ffOnly; }
    public boolean isQuiet() { return quiet; }
    public boolean isVerbose() { return verbose; }
}
