package com.sodol.git_warp_drive;

/**
 * Functional interface for git command options.
 */
@FunctionalInterface
public interface Option {
    void apply(GitCommand cmd);
    
    static Option none() {
        return cmd -> {};
    }
    
    static Option when(boolean condition, Option option) {
        return condition ? option : none();
    }
}
