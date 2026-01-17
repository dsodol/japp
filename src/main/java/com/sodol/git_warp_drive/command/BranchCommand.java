package com.sodol.git_warp_drive.command;

/**
 * Git branch command.
 */
public final class BranchCommand extends GitCommand {
    
    private String name;
    private String startPoint;
    private boolean delete;
    private boolean forceDelete;
    private boolean move;
    private String newName;
    private boolean list;
    private boolean all;
    private boolean remotes;
    private boolean setUpstream;
    private String upstream;
    private boolean unsetUpstream;
    private boolean verbose;
    
    @Override
    public String subcommand() {
        return "branch";
    }
    
    /**
     * Create a new branch.
     */
    public BranchCommand create(String name) {
        this.name = name;
        return this;
    }
    
    /**
     * Create branch at a specific start point.
     */
    public BranchCommand startPoint(String ref) {
        this.startPoint = ref;
        return this;
    }
    
    /**
     * Delete a branch.
     */
    public BranchCommand delete(String name) {
        this.name = name;
        this.delete = true;
        return this;
    }
    
    /**
     * Force delete a branch.
     */
    public BranchCommand forceDelete(String name) {
        this.name = name;
        this.forceDelete = true;
        return this;
    }
    
    /**
     * Rename a branch.
     */
    public BranchCommand move(String oldName, String newName) {
        this.name = oldName;
        this.newName = newName;
        this.move = true;
        return this;
    }
    
    /**
     * List branches.
     */
    public BranchCommand list() {
        this.list = true;
        return this;
    }
    
    /**
     * List all branches (local and remote).
     */
    public BranchCommand all() {
        this.all = true;
        return this;
    }
    
    /**
     * List remote branches only.
     */
    public BranchCommand remotes() {
        this.remotes = true;
        return this;
    }
    
    /**
     * Set upstream tracking branch.
     */
    public BranchCommand setUpstream(String upstream) {
        this.setUpstream = true;
        this.upstream = upstream;
        return this;
    }
    
    /**
     * Remove upstream tracking.
     */
    public BranchCommand unsetUpstream() {
        this.unsetUpstream = true;
        return this;
    }
    
    public BranchCommand verbose() {
        this.verbose = true;
        return this;
    }
    
    public String name() { return name; }
    public String startPoint() { return startPoint; }
    public boolean isDelete() { return delete; }
    public boolean isForceDelete() { return forceDelete; }
    public boolean isMove() { return move; }
    public String newName() { return newName; }
    public boolean isList() { return list; }
    public boolean isAll() { return all; }
    public boolean isRemotes() { return remotes; }
    public boolean isSetUpstream() { return setUpstream; }
    public String upstream() { return upstream; }
    public boolean isUnsetUpstream() { return unsetUpstream; }
    public boolean isVerbose() { return verbose; }
}
