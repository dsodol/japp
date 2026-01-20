package com.sodol.git_warp_drive.checkout;

import com.sodol.git_warp_drive.Option;
import java.util.Objects;

public final class CheckoutOptions {
    private CheckoutOptions() {}
    
    public static Option ref(String ref) {
        Objects.requireNonNull(ref);
        return cmd -> cmd.addArgument(ref);
    }
    
    public static Option branch(String name) {
        Objects.requireNonNull(name);
        return cmd -> {
            cmd.addOption("-b");
            cmd.addArgument(name);
        };
    }
    
    public static Option orphan(String name) {
        Objects.requireNonNull(name);
        return cmd -> {
            cmd.addOption("--orphan");
            cmd.addArgument(name);
        };
    }
    
    public static Option ours() {
        return cmd -> cmd.addOption("--ours");
    }
    
    public static Option theirs() {
        return cmd -> cmd.addOption("--theirs");
    }
    
    public static Option force() {
        return cmd -> cmd.addOption("--force");
    }
    
    public static Option path(String path) {
        Objects.requireNonNull(path);
        return cmd -> {
            cmd.addOption("--");
            cmd.addArgument(path);
        };
    }
}
