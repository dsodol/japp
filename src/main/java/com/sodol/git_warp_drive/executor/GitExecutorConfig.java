package com.sodol.git_warp_drive.executor;

import com.sodol.infra.SandboxRegistry;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

/**
 * Configuration for git command execution.
 * 
 * <p>Includes security controls for restricting which repositories can be accessed
 * and which paths can be used, plus per-repository locking for thread safety.
 */
public final class GitExecutorConfig {
    
    private final String gitExecutable;
    private final Duration defaultTimeout;
    private final Map<String, String> environmentVariables;
    private final RepositoryPolicy repositoryPolicy;
    private final SandboxRegistry pathSandbox;
    private final ConcurrentMap<Path, ReentrantLock> repoLocks;
    
    private GitExecutorConfig(Builder builder) {
        this.gitExecutable = builder.gitExecutable;
        this.defaultTimeout = builder.defaultTimeout;
        this.environmentVariables = Map.copyOf(builder.environmentVariables);
        this.repositoryPolicy = builder.repositoryPolicy;
        this.pathSandbox = builder.pathSandbox;
        this.repoLocks = new ConcurrentHashMap<>();
    }
    
    public static Builder builder() {
        return new Builder();
    }
    
    public String gitExecutable() { return gitExecutable; }
    public Duration defaultTimeout() { return defaultTimeout; }
    public Map<String, String> environmentVariables() { return environmentVariables; }
    public RepositoryPolicy repositoryPolicy() { return repositoryPolicy; }
    public SandboxRegistry pathSandbox() { return pathSandbox; }
    
    /**
     * Check if accessing the given repository URL is allowed.
     */
    public boolean isRepositoryAllowed(String url) {
        return repositoryPolicy.isAllowed(url);
    }
    
    /**
     * Get or create a lock for the given repository path.
     * 
     * <p>The path is normalized to ensure the same lock is returned
     * for equivalent paths. For git repos, the .git directory or 
     * working directory both map to the same lock.
     * 
     * @param repoPath path to the repository (working dir or .git)
     * @return a ReentrantLock for this repository
     */
    public ReentrantLock lockFor(Path repoPath) {
        Path normalized = normalizeRepoPath(repoPath);
        return repoLocks.computeIfAbsent(normalized, k -> new ReentrantLock());
    }
    
    /**
     * Normalize a repository path to its canonical form.
     * 
     * <p>Strips trailing .git, resolves to real path.
     */
    private Path normalizeRepoPath(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        
        // If path ends with .git, use parent
        if (absolute.getFileName() != null && 
            absolute.getFileName().toString().equals(".git")) {
            absolute = absolute.getParent();
        }
        
        // Try to resolve to real path for consistency
        try {
            return absolute.toRealPath();
        } catch (IOException e) {
            return absolute;
        }
    }
    
    /**
     * Policy for controlling which repositories can be accessed.
     */
    public interface RepositoryPolicy {
        boolean isAllowed(String repositoryUrl);
        
        /** Allow all repositories (default, no restrictions). */
        static RepositoryPolicy allowAll() {
            return url -> true;
        }
        
        /** Deny all repositories. */
        static RepositoryPolicy denyAll() {
            return url -> false;
        }
        
        /** Allow only repositories matching the whitelist. */
        static RepositoryPolicy whitelist(Collection<String> allowedPatterns) {
            List<Pattern> patterns = allowedPatterns.stream()
                .map(Pattern::compile)
                .toList();
            return url -> patterns.stream().anyMatch(p -> p.matcher(url).matches());
        }
        
        /** Allow only repositories under specified hosts. */
        static RepositoryPolicy allowHosts(String... hosts) {
            Set<String> allowed = Set.of(hosts);
            return url -> {
                // Extract host from URL
                String host = extractHost(url);
                return host != null && allowed.contains(host);
            };
        }
        
        /** Allow only local file paths (no network access). */
        static RepositoryPolicy localOnly() {
            return url -> url != null && 
                (url.startsWith("/") || url.startsWith("file://") || 
                 url.matches("^[A-Za-z]:[\\\\/].*")); // Windows paths
        }
        
        /** Allow only paths under specified directories. */
        static RepositoryPolicy allowPaths(Path... allowedRoots) {
            List<Path> roots = Arrays.stream(allowedRoots)
                .map(Path::toAbsolutePath)
                .map(Path::normalize)
                .toList();
            return url -> {
                if (url == null) return false;
                try {
                    Path urlPath = Path.of(url.replace("file://", ""))
                        .toAbsolutePath()
                        .normalize();
                    return roots.stream().anyMatch(urlPath::startsWith);
                } catch (Exception e) {
                    return false; // Not a valid path
                }
            };
        }
        
        /** Combine policies: all must allow. */
        default RepositoryPolicy and(RepositoryPolicy other) {
            return url -> this.isAllowed(url) && other.isAllowed(url);
        }
        
        /** Combine policies: any must allow. */
        default RepositoryPolicy or(RepositoryPolicy other) {
            return url -> this.isAllowed(url) || other.isAllowed(url);
        }
        
        private static String extractHost(String url) {
            if (url == null) return null;
            // Handle git@host:path format
            if (url.contains("@") && url.contains(":") && !url.contains("://")) {
                int atIndex = url.indexOf('@');
                int colonIndex = url.indexOf(':', atIndex);
                if (colonIndex > atIndex) {
                    return url.substring(atIndex + 1, colonIndex);
                }
            }
            // Handle https://host/path format
            if (url.contains("://")) {
                try {
                    int start = url.indexOf("://") + 3;
                    int end = url.indexOf('/', start);
                    if (end < 0) end = url.length();
                    String hostPort = url.substring(start, end);
                    // Remove port if present
                    int portIndex = hostPort.indexOf(':');
                    return portIndex > 0 ? hostPort.substring(0, portIndex) : hostPort;
                } catch (Exception e) {
                    return null;
                }
            }
            return null;
        }
    }
    
    public static final class Builder {
        private String gitExecutable = "git";
        private Duration defaultTimeout = Duration.ofMinutes(5);
        private Map<String, String> environmentVariables = new HashMap<>();
        private RepositoryPolicy repositoryPolicy = RepositoryPolicy.allowAll();
        private SandboxRegistry pathSandbox;
        
        public Builder gitExecutable(String path) {
            this.gitExecutable = Objects.requireNonNull(path);
            return this;
        }
        
        public Builder defaultTimeout(Duration timeout) {
            this.defaultTimeout = Objects.requireNonNull(timeout);
            return this;
        }
        
        public Builder environmentVariable(String key, String value) {
            this.environmentVariables.put(key, value);
            return this;
        }
        
        public Builder environmentVariables(Map<String, String> vars) {
            this.environmentVariables.putAll(vars);
            return this;
        }
        
        /**
         * Set the repository access policy.
         * 
         * <p>Examples:
         * <pre>{@code
         * // Only allow GitHub and GitLab
         * .repositoryPolicy(RepositoryPolicy.allowHosts("github.com", "gitlab.com"))
         * 
         * // Only allow local repositories
         * .repositoryPolicy(RepositoryPolicy.localOnly())
         * 
         * // Only allow repos under /approved/repos
         * .repositoryPolicy(RepositoryPolicy.allowPaths(Path.of("/approved/repos")))
         * 
         * // Whitelist specific repos
         * .repositoryPolicy(RepositoryPolicy.whitelist(List.of(
         *     "https://github\\.com/myorg/.*",
         *     "git@github\\.com:myorg/.*"
         * )))
         * }</pre>
         */
        public Builder repositoryPolicy(RepositoryPolicy policy) {
            this.repositoryPolicy = Objects.requireNonNull(policy);
            return this;
        }
        
        /**
         * Set the SandboxRegistry for resolving virtual paths to real paths.
         * Required — must be set before build().
         */
        public Builder pathSandbox(SandboxRegistry sandbox) {
            this.pathSandbox = Objects.requireNonNull(sandbox, "pathSandbox required");
            return this;
        }

        public GitExecutorConfig build() {
            Objects.requireNonNull(pathSandbox, "pathSandbox must be set");
            return new GitExecutorConfig(this);
        }
    }
}
