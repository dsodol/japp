package com.sodol.git_warp_drive.init;

import com.sodol.git_warp_drive.Option;
import java.util.Objects;

public final class InitOptions {
    private InitOptions() {}
    
    public static Option bare() {
        return cmd -> cmd.addOption("--bare");
    }
    
    public static Option quiet() {
        return cmd -> cmd.addOption("--quiet");
    }
    
    public static Option initialBranch(String name) {
        Objects.requireNonNull(name);
        return cmd -> cmd.addOption("--initial-branch", name);
    }
    
    public static Option directory(String path) {
        Objects.requireNonNull(path);
        return cmd -> cmd.addArgument(path);
    }
}
