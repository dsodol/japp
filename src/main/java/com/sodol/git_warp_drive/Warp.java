package com.sodol.git_warp_drive;

import com.sodol.git_warp_drive.command.*;
import com.sodol.git_warp_drive.command.GitCommand;
import com.sodol.git_warp_drive.exception.GitException;
import com.sodol.git_warp_drive.executor.CommandExecutor;
import com.sodol.git_warp_drive.executor.GitExecutorConfig;

/**
 * WarpDrive entry point.
 * 
 * <p>Create typed command objects, execute them.
 * 
 * <pre>{@code
 * Warp warp = new Warp();
 * 
 * // Clone
 * GitResult result = warp.execute(new CloneCommand()
 *     .repository("https://github.com/user/repo")
 *     .destination(Path.of("/home/app/repos/myrepo"))
 *     .depth(1));
 * 
 * // Commit
 * warp.execute(new CommitCommand()
 *     .workingDirectory(repoPath)
 *     .message("Fix bug")
 *     .all());
 * 
 * // Push
 * warp.execute(new PushCommand()
 *     .workingDirectory(repoPath)
 *     .remote("origin")
 *     .refspec("main"));
 * }</pre>
 * 
 * <h2>Security</h2>
 * 
 * <p>All fields are typed. The executor reads fields directly:
 * <ul>
 *   <li>URL fields validated against repository policy</li>
 *   <li>Path fields validated against SandboxRegistry</li>
 *   <li>No string parsing - if it compiles, fields are known</li>
 * </ul>
 * 
 * <p>There is no way to inject arbitrary arguments because there are no
 * string-based argument APIs. The executor knows exactly what every field means.
 */
public final class Warp {

    private final CommandExecutor executor;

    public Warp(GitExecutorConfig config) {
        this.executor = new CommandExecutor(config);
    }

    public Warp(CommandExecutor executor) {
        this.executor = executor;
    }
    
    /**
     * Execute a git command.
     */
    public GitResult execute(GitCommand cmd) throws GitException {
        return executor.execute(cmd);
    }

    /**
     * Execute a git command, optionally suppressing the execution log for
     * read-only commands.
     *
     * @param logReadOnlyOps if false, read-only commands are not trace-logged
     */
    public GitResult execute(GitCommand cmd, boolean logReadOnlyOps) throws GitException {
        return executor.execute(cmd, logReadOnlyOps);
    }
    
    /**
     * Check if git is available.
     */
    public boolean isGitAvailable() {
        return executor.isGitAvailable();
    }
    
    /**
     * Get the git version.
     */
    public String getGitVersion() throws GitException {
        return executor.getGitVersion();
    }
    
    /**
     * Get the underlying executor.
     */
    public CommandExecutor executor() {
        return executor;
    }
}
