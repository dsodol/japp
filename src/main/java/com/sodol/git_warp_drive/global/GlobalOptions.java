package com.sodol.git_warp_drive.global;

import com.sodol.git_warp_drive.Option;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;

/**
 * Global git options applied before subcommand.
 */
public final class GlobalOptions {
    private GlobalOptions() {}
    
    public static Option workingDirectory(Path dir) {
        Objects.requireNonNull(dir, "working directory must not be null");
        return cmd -> cmd.workingDirectory(dir);
    }
    
    public static Option workingDirectory(String dir) {
        Objects.requireNonNull(dir, "working directory must not be null");
        return cmd -> cmd.workingDirectory(Path.of(dir));
    }
    
    public static Option timeout(Duration timeout) {
        Objects.requireNonNull(timeout, "timeout must not be null");
        return cmd -> cmd.timeout(timeout);
    }
    
    /**
     * Set a git config option for this command.
     * 
     * <p><strong>Security Warning:</strong> The key and value are passed directly to git.
     * Never pass untrusted input. Malicious values for keys like {@code core.sshCommand},
     * {@code core.hookPath}, or {@code http.proxy} can result in arbitrary code execution.
     * 
     * @param key the config key (e.g., "user.email")
     * @param value the config value
     * @return an option that sets this config
     */
    public static Option config(String key, String value) {
        Objects.requireNonNull(key, "config key must not be null");
        Objects.requireNonNull(value, "config value must not be null");
        return cmd -> cmd.addGlobalOption("-c", key + "=" + value);
    }
    
    public static Option gitDir(Path dir) {
        Objects.requireNonNull(dir, "git dir must not be null");
        return cmd -> cmd.addGlobalOption("--git-dir", dir.toString());
    }
}
