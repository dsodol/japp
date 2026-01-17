package com.sodol.git_warp_drive.command;

/**
 * Git commit command.
 */
public final class CommitCommand extends GitCommand {
    
    private String message;
    private boolean all;
    private boolean amend;
    private boolean allowEmpty;
    private boolean allowEmptyMessage;
    private boolean noVerify;
    private String author;
    
    @Override
    public String subcommand() {
        return "commit";
    }
    
    /**
     * Commit message.
     */
    public CommitCommand message(String message) {
        this.message = message;
        return this;
    }
    
    /**
     * Stage all modified and deleted files before committing.
     */
    public CommitCommand all() {
        this.all = true;
        return this;
    }
    
    /**
     * Amend the previous commit.
     */
    public CommitCommand amend() {
        this.amend = true;
        return this;
    }
    
    /**
     * Allow creating a commit with no changes.
     */
    public CommitCommand allowEmpty() {
        this.allowEmpty = true;
        return this;
    }
    
    /**
     * Allow empty commit message.
     */
    public CommitCommand allowEmptyMessage() {
        this.allowEmptyMessage = true;
        return this;
    }
    
    /**
     * Bypass pre-commit and commit-msg hooks.
     */
    public CommitCommand noVerify() {
        this.noVerify = true;
        return this;
    }
    
    /**
     * Override the author.
     */
    public CommitCommand author(String author) {
        this.author = author;
        return this;
    }
    
    public String message() { return message; }
    public boolean isAll() { return all; }
    public boolean isAmend() { return amend; }
    public boolean isAllowEmpty() { return allowEmpty; }
    public boolean isAllowEmptyMessage() { return allowEmptyMessage; }
    public boolean isNoVerify() { return noVerify; }
    public String author() { return author; }
}
