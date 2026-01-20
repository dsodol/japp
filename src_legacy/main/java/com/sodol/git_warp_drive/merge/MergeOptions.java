package com.sodol.git_warp_drive.merge;

import com.sodol.git_warp_drive.Option;
import java.util.Objects;

public final class MergeOptions {
    private MergeOptions() {}
    
    public static Option branch(String name) {
        Objects.requireNonNull(name);
        return cmd -> cmd.addArgument(name);
    }
    
    public static Option noFastForward() {
        return cmd -> cmd.addOption("--no-ff");
    }
    
    public static Option fastForwardOnly() {
        return cmd -> cmd.addOption("--ff-only");
    }
    
    public static Option squash() {
        return cmd -> cmd.addOption("--squash");
    }
    
    public static Option message(String msg) {
        Objects.requireNonNull(msg);
        return cmd -> cmd.addOption("--message", msg);
    }
    
    public static Option abort() {
        return cmd -> cmd.addOption("--abort");
    }
    
    public static Option continueOp() {
        return cmd -> cmd.addOption("--continue");
    }
    
    public static Option noCommit() {
        return cmd -> cmd.addOption("--no-commit");
    }
    
    public static Option strategy(String strategy) {
        Objects.requireNonNull(strategy);
        return cmd -> cmd.addOption("--strategy", strategy);
    }
}
