package com.sodol.git_warp_drive.command;

/**
 * Git init command.
 */
public final class InitCommand extends GitCommand {
    
    private String initialBranch;
    private boolean bare;
    private boolean quiet;
    
    @Override
    public String subcommand() {
        return "init";
    }
    
    public InitCommand initialBranch(String branch) {
        this.initialBranch = branch;
        return this;
    }
    
    public InitCommand bare() {
        this.bare = true;
        return this;
    }
    
    public InitCommand quiet() {
        this.quiet = true;
        return this;
    }
    
    public String initialBranch() { return initialBranch; }
    public boolean isBare() { return bare; }
    public boolean isQuiet() { return quiet; }
}
