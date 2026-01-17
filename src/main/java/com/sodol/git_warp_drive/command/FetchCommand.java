package com.sodol.git_warp_drive.command;

/**
 * Git fetch command.
 */
public final class FetchCommand extends GitCommand {
    
    // URL or remote name - validated against policy
    private String remote;
    
    private String refspec;
    private boolean all;
    private boolean prune;
    private boolean pruneTags;
    private boolean tags;
    private boolean noTags;
    private Integer depth;
    private boolean unshallow;
    private boolean dryRun;
    private boolean quiet;
    private boolean verbose;
    
    @Override
    public String subcommand() {
        return "fetch";
    }
    
    public FetchCommand remote(String remote) {
        this.remote = remote;
        return this;
    }
    
    public FetchCommand refspec(String refspec) {
        this.refspec = refspec;
        return this;
    }
    
    public FetchCommand all() {
        this.all = true;
        return this;
    }
    
    public FetchCommand prune() {
        this.prune = true;
        return this;
    }
    
    public FetchCommand pruneTags() {
        this.pruneTags = true;
        return this;
    }
    
    public FetchCommand tags() {
        this.tags = true;
        return this;
    }
    
    public FetchCommand noTags() {
        this.noTags = true;
        return this;
    }
    
    public FetchCommand depth(int depth) {
        this.depth = depth;
        return this;
    }
    
    public FetchCommand unshallow() {
        this.unshallow = true;
        return this;
    }
    
    public FetchCommand dryRun() {
        this.dryRun = true;
        return this;
    }
    
    public FetchCommand quiet() {
        this.quiet = true;
        return this;
    }
    
    public FetchCommand verbose() {
        this.verbose = true;
        return this;
    }
    
    public String remote() { return remote; }
    public String refspec() { return refspec; }
    public boolean isAll() { return all; }
    public boolean isPrune() { return prune; }
    public boolean isPruneTags() { return pruneTags; }
    public boolean isTags() { return tags; }
    public boolean isNoTags() { return noTags; }
    public Integer depth() { return depth; }
    public boolean isUnshallow() { return unshallow; }
    public boolean isDryRun() { return dryRun; }
    public boolean isQuiet() { return quiet; }
    public boolean isVerbose() { return verbose; }
}
