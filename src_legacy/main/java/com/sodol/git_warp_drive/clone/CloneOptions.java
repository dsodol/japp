package com.sodol.git_warp_drive.clone;

import com.sodol.git_warp_drive.Option;
import java.nio.file.Path;
import java.util.Objects;

public final class CloneOptions {
    private CloneOptions() {}
    
    public static Option repository(String url) {
        Objects.requireNonNull(url);
        if (url.isBlank()) throw new IllegalArgumentException("repository URL must not be blank");
        return cmd -> cmd.addArgument(url);
    }
    
    public static Option directory(String path) {
        Objects.requireNonNull(path);
        return cmd -> cmd.addArgument(path);
    }
    
    public static Option directory(Path path) {
        Objects.requireNonNull(path);
        return cmd -> cmd.addArgument(path.toString());
    }
    
    public static Option depth(int depth) {
        if (depth <= 0) throw new IllegalArgumentException("depth must be positive: " + depth);
        return cmd -> cmd.addOption("--depth", String.valueOf(depth));
    }
    
    public static Option branch(String name) {
        Objects.requireNonNull(name);
        return cmd -> cmd.addOption("--branch", name);
    }
    
    public static Option singleBranch() {
        return cmd -> cmd.addOption("--single-branch");
    }
    
    public static Option bare() {
        return cmd -> cmd.addOption("--bare");
    }
    
    public static Option mirror() {
        return cmd -> cmd.addOption("--mirror");
    }
    
    public static Option noCheckout() {
        return cmd -> cmd.addOption("--no-checkout");
    }
    
    public static Option origin(String name) {
        Objects.requireNonNull(name);
        return cmd -> cmd.addOption("--origin", name);
    }
    
    public static Option quiet() {
        return cmd -> cmd.addOption("--quiet");
    }
    
    public static Option verbose() {
        return cmd -> cmd.addOption("--verbose");
    }
    
    public static Option recurseSubmodules() {
        return cmd -> cmd.addOption("--recurse-submodules");
    }
    
    public static Option shallowSubmodules() {
        return cmd -> cmd.addOption("--shallow-submodules");
    }
    
    public static Option filter(String filterSpec) {
        Objects.requireNonNull(filterSpec);
        return cmd -> cmd.addOptionWithEquals("--filter", filterSpec);
    }
    
    public static Option filterBlobNone() {
        return filter("blob:none");
    }
}
