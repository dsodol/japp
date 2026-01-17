package com.sodol.git_warp_drive;

import com.sodol.git_warp_drive.executor.GitExecutor;
import com.sodol.git_warp_drive.executor.ZtExecGitExecutor;
import com.sodol.git_warp_drive.exception.GitException;

import java.util.Objects;

/**
 * Main entry point for GitWarpDrive.
 * 
 * Usage:
 *   GitResult result = Git.clone(
 *       CloneOptions.repository("https://github.com/user/repo"),
 *       CloneOptions.depth(1)
 *   );
 */
public final class Git {
    
    private static volatile GitExecutor defaultExecutor;

    private Git() {}

    /**
     * Get the default executor. Must be set first via setDefaultExecutor().
     * @throws IllegalStateException if no executor has been set
     */
    public static GitExecutor executor() {
        if (defaultExecutor == null) {
            throw new IllegalStateException("No executor set. Call Git.setDefaultExecutor() first.");
        }
        return defaultExecutor;
    }
    
    public static void setDefaultExecutor(GitExecutor executor) {
        defaultExecutor = Objects.requireNonNull(executor);
    }
    
    public static void resetExecutor() {
        defaultExecutor = null;
    }
    
    public static Option cond(boolean condition, Option option) {
        return Option.when(condition, option);
    }
    
    // --- Command methods ---
    
    public static GitResult cloneRepo(Option... options) throws GitException {
        return execute("clone", options);
    }
    
    public static GitResult init(Option... options) throws GitException {
        return execute("init", options);
    }
    
    public static GitResult add(Option... options) throws GitException {
        return execute("add", options);
    }
    
    public static GitResult commit(Option... options) throws GitException {
        return execute("commit", options);
    }
    
    public static GitResult push(Option... options) throws GitException {
        return execute("push", options);
    }
    
    public static GitResult pull(Option... options) throws GitException {
        return execute("pull", options);
    }
    
    public static GitResult fetch(Option... options) throws GitException {
        return execute("fetch", options);
    }
    
    public static GitResult checkout(Option... options) throws GitException {
        return execute("checkout", options);
    }
    
    public static GitResult branch(Option... options) throws GitException {
        return execute("branch", options);
    }
    
    public static GitResult merge(Option... options) throws GitException {
        return execute("merge", options);
    }
    
    public static GitResult status(Option... options) throws GitException {
        return execute("status", options);
    }
    
    public static GitResult log(Option... options) throws GitException {
        return execute("log", options);
    }
    
    public static GitResult diff(Option... options) throws GitException {
        return execute("diff", options);
    }
    
    public static GitResult reset(Option... options) throws GitException {
        return execute("reset", options);
    }
    
    public static GitResult revParse(Option... options) throws GitException {
        return execute("rev-parse", options);
    }
    
    public static GitResult config(Option... options) throws GitException {
        return execute("config", options);
    }
    
    public static GitResult execute(String subcommand, Option... options) throws GitException {
        GitCommand cmd = new GitCommand(subcommand);
        for (Option option : options) {
            option.apply(cmd);
        }
        return executor().execute(cmd);
    }
}
