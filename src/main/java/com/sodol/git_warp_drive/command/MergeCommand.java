package com.sodol.git_warp_drive.command;

/**
 * Git merge command.
 */
public final class MergeCommand extends GitCommand {
    
    private String ref;
    private String message;
    private boolean ff;
    private boolean noFf;
    private boolean ffOnly;
    private boolean squash;
    private boolean abort;
    private boolean continueOp;
    private boolean quit;
    private boolean noCommit;
    private boolean quiet;
    private boolean verbose;
    
    @Override
    public String subcommand() {
        return "merge";
    }
    
    /**
     * Merge the specified branch/commit.
     */
    public MergeCommand ref(String ref) {
        this.ref = ref;
        return this;
    }
    
    /**
     * Set the merge commit message.
     */
    public MergeCommand message(String message) {
        this.message = message;
        return this;
    }
    
    public MergeCommand ff() {
        this.ff = true;
        return this;
    }
    
    public MergeCommand noFf() {
        this.noFf = true;
        return this;
    }
    
    public MergeCommand ffOnly() {
        this.ffOnly = true;
        return this;
    }
    
    public MergeCommand squash() {
        this.squash = true;
        return this;
    }
    
    public MergeCommand abort() {
        this.abort = true;
        return this;
    }
    
    public MergeCommand continueOp() {
        this.continueOp = true;
        return this;
    }
    
    public MergeCommand quit() {
        this.quit = true;
        return this;
    }
    
    public MergeCommand noCommit() {
        this.noCommit = true;
        return this;
    }
    
    public MergeCommand quiet() {
        this.quiet = true;
        return this;
    }
    
    public MergeCommand verbose() {
        this.verbose = true;
        return this;
    }
    
    public String ref() { return ref; }
    public String message() { return message; }
    public boolean isFf() { return ff; }
    public boolean isNoFf() { return noFf; }
    public boolean isFfOnly() { return ffOnly; }
    public boolean isSquash() { return squash; }
    public boolean isAbort() { return abort; }
    public boolean isContinueOp() { return continueOp; }
    public boolean isQuit() { return quit; }
    public boolean isNoCommit() { return noCommit; }
    public boolean isQuiet() { return quiet; }
    public boolean isVerbose() { return verbose; }
}
