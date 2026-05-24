package com.sodol.git_warp_drive.command;

/**
 * Git rev-parse command.
 */
public final class RevParseCommand extends GitCommand {
    
    private String ref;
    private boolean showToplevel;
    private boolean gitDir;
    private boolean isInsideWorkTree;
    private boolean isBareRepository;
    private boolean short_;
    private boolean verify;
    private boolean abbrevRef;
    
    @Override
    public String subcommand() {
        return "rev-parse";
    }

    @Override
    public boolean isReadOnly() {
        return true;
    }
    
    /**
     * Parse a ref.
     */
    public RevParseCommand ref(String ref) {
        this.ref = ref;
        return this;
    }
    
    /**
     * Show the path of the top-level directory.
     */
    public RevParseCommand showToplevel() {
        this.showToplevel = true;
        return this;
    }
    
    /**
     * Show the path of the .git directory.
     */
    public RevParseCommand gitDir() {
        this.gitDir = true;
        return this;
    }
    
    /**
     * Check if inside a work tree.
     */
    public RevParseCommand checkInsideWorkTree() {
        this.isInsideWorkTree = true;
        return this;
    }
    
    /**
     * Check if this is a bare repository.
     */
    public RevParseCommand checkBareRepository() {
        this.isBareRepository = true;
        return this;
    }
    
    /**
     * Show abbreviated hash.
     */
    public RevParseCommand short_() {
        this.short_ = true;
        return this;
    }
    
    /**
     * Verify that the ref exists.
     */
    public RevParseCommand verify() {
        this.verify = true;
        return this;
    }
    
    /**
     * Show abbreviated ref name.
     */
    public RevParseCommand abbrevRef() {
        this.abbrevRef = true;
        return this;
    }
    
    public String ref() { return ref; }
    public boolean isShowToplevel() { return showToplevel; }
    public boolean isGitDir() { return gitDir; }
    public boolean isInsideWorkTree() { return isInsideWorkTree; }
    public boolean isBareRepository() { return isBareRepository; }
    public boolean isShort() { return short_; }
    public boolean isVerify() { return verify; }
    public boolean isAbbrevRef() { return abbrevRef; }
}
