package com.sodol.git_warp_drive.command;

/**
 * Git config command.
 */
public final class ConfigCommand extends GitCommand {
    
    public enum Scope {
        LOCAL, GLOBAL, SYSTEM
    }
    
    private String key;
    private String value;
    private boolean get;
    private boolean unset;
    private boolean list;
    private Scope scope;
    
    @Override
    public String subcommand() {
        return "config";
    }
    
    /**
     * Get a config value.
     */
    public ConfigCommand get(String key) {
        this.key = key;
        this.get = true;
        return this;
    }
    
    /**
     * Set a config value.
     */
    public ConfigCommand set(String key, String value) {
        this.key = key;
        this.value = value;
        return this;
    }
    
    /**
     * Unset a config value.
     */
    public ConfigCommand unset(String key) {
        this.key = key;
        this.unset = true;
        return this;
    }
    
    /**
     * List all config values.
     */
    public ConfigCommand list() {
        this.list = true;
        return this;
    }
    
    /**
     * Use local (repository) config.
     */
    public ConfigCommand local() {
        this.scope = Scope.LOCAL;
        return this;
    }
    
    /**
     * Use global (user) config.
     */
    public ConfigCommand global() {
        this.scope = Scope.GLOBAL;
        return this;
    }
    
    /**
     * Use system config.
     */
    public ConfigCommand system() {
        this.scope = Scope.SYSTEM;
        return this;
    }
    
    public String key() { return key; }
    public String value() { return value; }
    public boolean isGet() { return get; }
    public boolean isUnset() { return unset; }
    public boolean isList() { return list; }
    public Scope scope() { return scope; }
}
