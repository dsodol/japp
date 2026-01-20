package com.sodol.git_warp_drive.log;

import com.sodol.git_warp_drive.Option;
import java.util.Objects;

public final class LogOptions {
    private LogOptions() {}
    
    public static Option oneline() {
        return cmd -> cmd.addOption("--oneline");
    }
    
    public static Option limit(int n) {
        if (n <= 0) throw new IllegalArgumentException("limit must be positive");
        return cmd -> cmd.addOption("-n", String.valueOf(n));
    }
    
    public static Option format(String fmt) {
        Objects.requireNonNull(fmt);
        return cmd -> cmd.addOptionWithEquals("--format", fmt);
    }
    
    public static Option graph() {
        return cmd -> cmd.addOption("--graph");
    }
    
    public static Option all() {
        return cmd -> cmd.addOption("--all");
    }
    
    public static Option since(String date) {
        Objects.requireNonNull(date);
        return cmd -> cmd.addOptionWithEquals("--since", date);
    }
    
    public static Option author(String pattern) {
        Objects.requireNonNull(pattern);
        return cmd -> cmd.addOptionWithEquals("--author", pattern);
    }
    
    public static Option ref(String ref) {
        Objects.requireNonNull(ref);
        return cmd -> cmd.addArgument(ref);
    }
}
