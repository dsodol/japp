package com.sodol.git_warp_drive.command;

/**
 * Git status command.
 */
public final class StatusCommand extends GitCommand {
    
    private boolean shortFormat;
    private boolean branch;
    private boolean porcelain;
    private boolean ignored;
    private boolean untrackedFiles;
    
    @Override
    public String subcommand() {
        return "status";
    }

    @Override
    public boolean isReadOnly() {
        return true;
    }
    
    /**
     * Show output in short format.
     */
    public StatusCommand shortFormat() {
        this.shortFormat = true;
        return this;
    }
    
    /**
     * Show branch information.
     */
    public StatusCommand branch() {
        this.branch = true;
        return this;
    }
    
    /**
     * Machine-readable output format.
     */
    public StatusCommand porcelain() {
        this.porcelain = true;
        return this;
    }
    
    /**
     * Show ignored files.
     */
    public StatusCommand ignored() {
        this.ignored = true;
        return this;
    }
    
    /**
     * Show untracked files.
     */
    public StatusCommand untrackedFiles() {
        this.untrackedFiles = true;
        return this;
    }
    
    public boolean isShortFormat() { return shortFormat; }
    public boolean hasBranch() { return branch; }
    public boolean isPorcelain() { return porcelain; }
    public boolean isIgnored() { return ignored; }
    public boolean isUntrackedFiles() { return untrackedFiles; }
}
