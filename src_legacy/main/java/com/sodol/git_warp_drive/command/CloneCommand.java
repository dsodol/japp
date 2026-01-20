package com.sodol.git_warp_drive.command;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Git clone command with typed fields.
 * 
 * <pre>{@code
 * CloneCommand cmd = new CloneCommand()
 *     .repository("https://github.com/user/repo")
 *     .destination(Path.of("/home/app/repos/myrepo"))
 *     .depth(1)
 *     .branch("main");
 * 
 * GitResult result = executor.execute(cmd);
 * }</pre>
 */
public final class CloneCommand extends GitCommand {
    
    // URL - validated against repository policy
    private String repository;
    
    // Path - validated against SandboxRegistry
    private Path destination;
    
    // Options
    private String branch;
    private Integer depth;
    private String origin;
    private boolean bare;
    private boolean mirror;
    private boolean singleBranch;
    private boolean noCheckout;
    private boolean recurseSubmodules;
    private boolean shallowSubmodules;
    private String filter;
    private boolean quiet;
    private boolean verbose;
    
    @Override
    public String subcommand() {
        return "clone";
    }
    
    /**
     * The repository URL to clone from.
     * <p>Validated against repository policy.
     */
    public CloneCommand repository(String url) {
        this.repository = Objects.requireNonNull(url, "repository URL required");
        return this;
    }
    
    /**
     * The destination directory path.
     * <p>Validated against path SandboxRegistry.
     */
    public CloneCommand destination(Path path) {
        this.destination = Objects.requireNonNull(path, "destination path required");
        return this;
    }
    
    /**
     * Clone only the specified branch.
     */
    public CloneCommand branch(String branch) {
        this.branch = branch;
        return this;
    }
    
    /**
     * Create a shallow clone with the specified depth.
     */
    public CloneCommand depth(int depth) {
        if (depth <= 0) throw new IllegalArgumentException("depth must be positive");
        this.depth = depth;
        return this;
    }
    
    /**
     * Use the specified name for the remote instead of 'origin'.
     */
    public CloneCommand origin(String name) {
        this.origin = name;
        return this;
    }
    
    /**
     * Create a bare repository.
     */
    public CloneCommand bare() {
        this.bare = true;
        return this;
    }
    
    /**
     * Create a mirror clone (implies bare).
     */
    public CloneCommand mirror() {
        this.mirror = true;
        return this;
    }
    
    /**
     * Clone only the history leading to the tip of a single branch.
     */
    public CloneCommand singleBranch() {
        this.singleBranch = true;
        return this;
    }
    
    /**
     * Don't checkout HEAD after cloning.
     */
    public CloneCommand noCheckout() {
        this.noCheckout = true;
        return this;
    }
    
    /**
     * Initialize and clone submodules.
     */
    public CloneCommand recurseSubmodules() {
        this.recurseSubmodules = true;
        return this;
    }
    
    /**
     * Clone submodules with shallow depth.
     */
    public CloneCommand shallowSubmodules() {
        this.shallowSubmodules = true;
        return this;
    }
    
    /**
     * Use a partial clone filter (e.g., "blob:none").
     */
    public CloneCommand filter(String filterSpec) {
        this.filter = filterSpec;
        return this;
    }
    
    /**
     * Filter to exclude all blobs (tree-only clone).
     */
    public CloneCommand filterBlobNone() {
        return filter("blob:none");
    }
    
    /**
     * Suppress progress output.
     */
    public CloneCommand quiet() {
        this.quiet = true;
        return this;
    }
    
    /**
     * Verbose output.
     */
    public CloneCommand verbose() {
        this.verbose = true;
        return this;
    }
    
    // Getters - executor reads these directly
    
    public String repository() { return repository; }
    public Path destination() { return destination; }
    public String branch() { return branch; }
    public Integer depth() { return depth; }
    public String origin() { return origin; }
    public boolean isBare() { return bare; }
    public boolean isMirror() { return mirror; }
    public boolean isSingleBranch() { return singleBranch; }
    public boolean isNoCheckout() { return noCheckout; }
    public boolean isRecurseSubmodules() { return recurseSubmodules; }
    public boolean isShallowSubmodules() { return shallowSubmodules; }
    public String filter() { return filter; }
    public boolean isQuiet() { return quiet; }
    public boolean isVerbose() { return verbose; }
}
