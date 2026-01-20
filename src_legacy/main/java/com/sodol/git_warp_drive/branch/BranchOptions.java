package com.sodol.git_warp_drive.branch;

import com.sodol.git_warp_drive.Option;
import java.util.Objects;

public final class BranchOptions {
    private BranchOptions() {}
    
    public static Option create(String name) {
        Objects.requireNonNull(name);
        return cmd -> cmd.addArgument(name);
    }
    
    public static Option delete(String name) {
        Objects.requireNonNull(name);
        return cmd -> {
            cmd.addOption("--delete");
            cmd.addArgument(name);
        };
    }
    
    public static Option forceDelete(String name) {
        Objects.requireNonNull(name);
        return cmd -> {
            cmd.addOption("-D");
            cmd.addArgument(name);
        };
    }
    
    public static Option move(String oldName, String newName) {
        Objects.requireNonNull(oldName);
        Objects.requireNonNull(newName);
        return cmd -> {
            cmd.addOption("--move");
            cmd.addArgument(oldName);
            cmd.addArgument(newName);
        };
    }
    
    public static Option list() {
        return cmd -> cmd.addOption("--list");
    }
    
    public static Option all() {
        return cmd -> cmd.addOption("--all");
    }
    
    public static Option remotes() {
        return cmd -> cmd.addOption("--remotes");
    }
    
    public static Option verbose() {
        return cmd -> cmd.addOption("--verbose");
    }
}
