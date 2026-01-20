package com.sodol.git_warp_drive.executor;

import com.sodol.git_warp_drive.GitCommand;
import com.sodol.git_warp_drive.GitResult;
import com.sodol.git_warp_drive.exception.GitException;

/**
 * Abstraction over git command execution.
 */
public interface GitExecutor {
    GitResult execute(GitCommand command) throws GitException;
    boolean isGitAvailable();
    String getGitVersion() throws GitException;
}
