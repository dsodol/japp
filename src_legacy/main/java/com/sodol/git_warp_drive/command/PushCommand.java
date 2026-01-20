package com.sodol.git_warp_drive.command;

/**
 * Git push command.
 * 
 * <p>The {@code remote} field is validated against repository policy.
 */
public final class PushCommand extends GitCommand {
    
    // URL or remote name - validated against policy
    private String remote;
    
    private String refspec;
    private boolean all;
    private boolean tags;
    private boolean force;
    private boolean forceWithLease;
    private boolean delete;
    private boolean dryRun;
    private boolean setUpstream;
    private boolean quiet;
    private boolean verbose;
    
    @Override
    public String subcommand() {
        return "push";
    }
    
    /**
     * The remote repository (URL or remote name).
     * <p>Validated against repository policy.
     */
    public PushCommand remote(String remote) {
        this.remote = remote;
        return this;
    }
    
    /**
     * The refspec (e.g., "main", "main:main", "refs/heads/feature").
     */
    public PushCommand refspec(String refspec) {
        this.refspec = refspec;
        return this;
    }
    
    /**
     * Push all branches.
     */
    public PushCommand all() {
        this.all = true;
        return this;
    }
    
    /**
     * Push all tags.
     */
    public PushCommand tags() {
        this.tags = true;
        return this;
    }
    
    /**
     * Force push (overwrites remote).
     */
    public PushCommand force() {
        this.force = true;
        return this;
    }
    
    /**
     * Force push with lease (safer than force).
     */
    public PushCommand forceWithLease() {
        this.forceWithLease = true;
        return this;
    }
    
    /**
     * Delete the remote ref.
     */
    public PushCommand delete() {
        this.delete = true;
        return this;
    }
    
    /**
     * Don't actually push, just show what would be done.
     */
    public PushCommand dryRun() {
        this.dryRun = true;
        return this;
    }
    
    /**
     * Set upstream tracking reference.
     */
    public PushCommand setUpstream() {
        this.setUpstream = true;
        return this;
    }
    
    public PushCommand quiet() {
        this.quiet = true;
        return this;
    }
    
    public PushCommand verbose() {
        this.verbose = true;
        return this;
    }
    
    public String remote() { return remote; }
    public String refspec() { return refspec; }
    public boolean isAll() { return all; }
    public boolean isTags() { return tags; }
    public boolean isForce() { return force; }
    public boolean isForceWithLease() { return forceWithLease; }
    public boolean isDelete() { return delete; }
    public boolean isDryRun() { return dryRun; }
    public boolean isSetUpstream() { return setUpstream; }
    public boolean isQuiet() { return quiet; }
    public boolean isVerbose() { return verbose; }
}
