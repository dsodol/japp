package com.sodol.git_warp_drive.exception;

/**
 * Thrown when an operation is attempted on a repository that violates the configured policy.
 */
public class RepositoryNotAllowedException extends GitException {
    
    private final String repositoryUrl;
    
    public RepositoryNotAllowedException(String repositoryUrl) {
        super("Repository access denied by policy: " + repositoryUrl);
        this.repositoryUrl = repositoryUrl;
    }
    
    public String repositoryUrl() {
        return repositoryUrl;
    }
}
