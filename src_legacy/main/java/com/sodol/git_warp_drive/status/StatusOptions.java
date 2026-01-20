package com.sodol.git_warp_drive.status;

import com.sodol.git_warp_drive.Option;

public final class StatusOptions {
    private StatusOptions() {}
    
    public static Option porcelain() {
        return cmd -> cmd.addOption("--porcelain");
    }
    
    public static Option porcelainV2() {
        return cmd -> cmd.addOption("--porcelain=v2");
    }
    
    public static Option short_() {
        return cmd -> cmd.addOption("--short");
    }
    
    public static Option branch() {
        return cmd -> cmd.addOption("--branch");
    }
    
    public static Option verbose() {
        return cmd -> cmd.addOption("--verbose");
    }
}
