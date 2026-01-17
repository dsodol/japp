package com.sodol.git_warp_drive.command;

/**
 * Git remote command.
 * 
 * <p>Subcommands: add, remove, rename, set-url, get-url, show, prune
 * 
 * <p>The {@code url} field is validated against repository policy.
 */
public final class RemoteCommand extends GitCommand {
    
    public enum Action {
        ADD, REMOVE, RENAME, SET_URL, GET_URL, SHOW, PRUNE, LIST
    }
    
    private Action action;
    private String name;
    private String newName;  // For rename
    
    // URL - validated against policy
    private String url;
    
    private boolean verbose;
    
    @Override
    public String subcommand() {
        return "remote";
    }
    
    /**
     * Add a new remote.
     */
    public RemoteCommand add(String name, String url) {
        this.action = Action.ADD;
        this.name = name;
        this.url = url;
        return this;
    }
    
    /**
     * Remove a remote.
     */
    public RemoteCommand remove(String name) {
        this.action = Action.REMOVE;
        this.name = name;
        return this;
    }
    
    /**
     * Rename a remote.
     */
    public RemoteCommand rename(String oldName, String newName) {
        this.action = Action.RENAME;
        this.name = oldName;
        this.newName = newName;
        return this;
    }
    
    /**
     * Set the URL of a remote.
     */
    public RemoteCommand setUrl(String name, String url) {
        this.action = Action.SET_URL;
        this.name = name;
        this.url = url;
        return this;
    }
    
    /**
     * Get the URL of a remote.
     */
    public RemoteCommand getUrl(String name) {
        this.action = Action.GET_URL;
        this.name = name;
        return this;
    }
    
    /**
     * Show information about a remote.
     */
    public RemoteCommand show(String name) {
        this.action = Action.SHOW;
        this.name = name;
        return this;
    }
    
    /**
     * Prune stale tracking branches.
     */
    public RemoteCommand prune(String name) {
        this.action = Action.PRUNE;
        this.name = name;
        return this;
    }
    
    /**
     * List remotes.
     */
    public RemoteCommand list() {
        this.action = Action.LIST;
        return this;
    }
    
    public RemoteCommand verbose() {
        this.verbose = true;
        return this;
    }
    
    public Action action() { return action; }
    public String name() { return name; }
    public String newName() { return newName; }
    public String url() { return url; }
    public boolean isVerbose() { return verbose; }
}
