package com.sodol.git_warp_drive.add;

import com.sodol.git_warp_drive.Option;
import java.util.Objects;

public final class AddOptions {
    private AddOptions() {}
    
    public static Option all() {
        return cmd -> cmd.addOption("--all");
    }
    
    public static Option update() {
        return cmd -> cmd.addOption("--update");
    }
    
    public static Option force() {
        return cmd -> cmd.addOption("--force");
    }
    
    public static Option dryRun() {
        return cmd -> cmd.addOption("--dry-run");
    }
    
    public static Option verbose() {
        return cmd -> cmd.addOption("--verbose");
    }
    
    public static Option pathspec(String path) {
        Objects.requireNonNull(path);
        return cmd -> cmd.addArgument(path);
    }
}
