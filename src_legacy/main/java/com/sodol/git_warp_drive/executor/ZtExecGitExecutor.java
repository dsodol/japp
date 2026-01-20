package com.sodol.git_warp_drive.executor;

import com.sodol.git_warp_drive.GitCommand;
import com.sodol.git_warp_drive.GitResult;
import com.sodol.git_warp_drive.exception.*;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.zeroturnaround.exec.ProcessExecutor;
import org.zeroturnaround.exec.ProcessResult;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Git executor implementation using zt-exec library.
 * 
 * <p>Supports repository access policies, path sandboxing, and per-repo locking.
 */
public final class ZtExecGitExecutor implements GitExecutor {
    
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    
    // Commands that access remote repositories
    private static final Set<String> REMOTE_COMMANDS = Set.of(
        "clone", "fetch", "push", "pull",           // Direct network access
        "remote", "submodule",                       // Configure/add remotes
        "archive", "ls-remote"                       // Other network commands
    );
    
    private final GitExecutorConfig config;

    public ZtExecGitExecutor(GitExecutorConfig config) {
        this.config = Objects.requireNonNull(config, "config must not be null");
    }
    
    @Override
    public GitResult execute(GitCommand command) throws GitException {
        Objects.requireNonNull(command, "command must not be null");
        
        List<String> args = command.toCommandList(config.gitExecutable());
        
        // Enforce repository policy for remote operations
        enforceRepositoryPolicy(args);

        Path workDir = command.workingDirectory();

        Duration timeout = command.timeout() != null ? command.timeout() : config.defaultTimeout();
        
        // Acquire per-repo lock if working directory specified
        ReentrantLock lock = null;
        if (workDir != null) {
            lock = config.lockFor(workDir);
            log.trace("Acquiring lock for repo: {}", workDir);
            lock.lock();
            log.trace("Lock acquired for repo: {}", workDir);
        }
        
        try {
            return executeWithLock(command, args, workDir, timeout);
        } finally {
            if (lock != null) {
                lock.unlock();
                log.trace("Lock released for repo: {}", workDir);
            }
        }
    }
    
    private GitResult executeWithLock(GitCommand command, List<String> args, 
                                       Path workDir, Duration timeout) throws GitException {
        
        if (log.isDebugEnabled()) {
            log.debug("Executing git command: {}", args.get(1));
        }
        if (log.isTraceEnabled()) {
            log.trace("Full command: {}", String.join(" ", args));
            log.trace("Working directory: {}", workDir);
            log.trace("Timeout: {}", timeout);
            if (!command.environmentVariables().isEmpty()) {
                log.trace("Command environment: {}", command.environmentVariables());
            }
        }
        
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        
        Instant startTime = Instant.now();
        
        try {
            ProcessExecutor executor = new ProcessExecutor()
                .command(args)
                .readOutput(true)
                .redirectOutput(stdout)
                .redirectError(stderr);
            
            if (workDir != null) {
                executor.directory(workDir.toFile());
            }
            
            if (timeout != null && !timeout.isZero() && !timeout.isNegative()) {
                executor.timeout(timeout.toMillis(), TimeUnit.MILLISECONDS);
            }
            
            // Apply environment variables from config
            if (!config.environmentVariables().isEmpty()) {
                executor.environment(config.environmentVariables());
            }
            
            // Apply environment variables from command (override config)
            if (!command.environmentVariables().isEmpty()) {
                executor.environment(command.environmentVariables());
            }
            
            // Allow any exit value - we handle it ourselves
            executor.exitValueAny();
            
            ProcessResult result = executor.execute();
            
            Duration duration = Duration.between(startTime, Instant.now());
            
            String stdoutStr = stdout.toString(StandardCharsets.UTF_8);
            String stderrStr = stderr.toString(StandardCharsets.UTF_8);
            
            if (log.isDebugEnabled()) {
                log.debug("Command completed: exit={}, duration={}ms", result.getExitValue(), duration.toMillis());
            }
            if (log.isTraceEnabled()) {
                log.trace("stdout ({} bytes): {}", stdoutStr.length(), truncate(stdoutStr, 500));
                log.trace("stderr ({} bytes): {}", stderrStr.length(), truncate(stderrStr, 500));
            }
            
            return new GitResult(
                result.getExitValue(),
                stdoutStr,
                stderrStr,
                duration,
                args
            );
            
        } catch (TimeoutException e) {
            Duration elapsed = Duration.between(startTime, Instant.now());
            log.warn("Command timed out after {}: {}", elapsed, args);
            throw new GitTimeoutException(
                "Git command timed out after " + elapsed,
                args, timeout, e
            );
            
        } catch (IOException e) {
            log.error("IO error executing: {}", args, e);
            throw new GitExecutionException(
                "Failed to execute git command: " + e.getMessage(),
                args, e
            );
            
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GitExecutionException("Git command interrupted", args, e);
        }
    }
    
    /**
     * Enforce repository access policy.
     */
    private void enforceRepositoryPolicy(List<String> args) throws RepositoryNotAllowedException {
        if (args.size() < 2) return;
        
        String subcommand = args.get(1);
        
        if (!REMOTE_COMMANDS.contains(subcommand)) {
            return;
        }
        
        String repoUrl = extractRepositoryUrl(args, subcommand);
        
        if (repoUrl != null && !config.isRepositoryAllowed(repoUrl)) {
            log.warn("Repository access denied by policy: {}", repoUrl);
            throw new RepositoryNotAllowedException(repoUrl);
        }
    }
    
    private String extractRepositoryUrl(List<String> args, String subcommand) {
        // Different commands have URLs in different positions
        // This extracts all potential URLs and returns the first that looks like a repo
        
        List<String> positional = new java.util.ArrayList<>();
        
        for (int i = 2; i < args.size(); i++) {
            String arg = args.get(i);
            
            // Check for --remote=<url> form (used by archive)
            if (arg.startsWith("--remote=")) {
                String url = arg.substring("--remote=".length());
                if (looksLikeRepository(url)) {
                    return url;
                }
            }
            
            if (arg.startsWith("-")) {
                // Skip options and their values
                if (arg.equals("--branch") || arg.equals("--depth") || 
                    arg.equals("--origin") || arg.equals("-b") || arg.equals("-o") ||
                    arg.equals("--remote") || arg.equals("--reference") ||
                    arg.equals("--config") || arg.equals("-c") ||
                    arg.equals("--upload-pack") || arg.equals("-u")) {
                    i++; // Skip value
                }
                continue;
            }
            
            positional.add(arg);
        }
        
        // Find URLs based on subcommand
        // remote add <name> <url>  -> URL is 2nd positional (index 1)
        // remote set-url <name> <url> -> URL is 2nd positional
        // submodule add <url> [<path>] -> URL is 1st positional (index 0)
        // ls-remote <url> -> URL is 1st positional
        // clone <url> [<dir>] -> URL is 1st positional
        // fetch/push/pull [<remote>] -> 1st positional might be URL or remote name
        
        if ("remote".equals(subcommand)) {
            // git remote add <name> <url> - URL is positional[1]
            // git remote set-url <name> <url> - URL is positional[1]
            if (positional.size() >= 3) {
                String maybeUrl = positional.get(2);
                if (looksLikeRepository(maybeUrl)) {
                    return maybeUrl;
                }
            }
        } else if ("submodule".equals(subcommand)) {
            // git submodule add <url> [<path>] - URL is positional[0] after "add"
            // First positional after subcommand is subcommand (add, update, etc.)
            if (positional.size() >= 2 && "add".equals(positional.get(0))) {
                String maybeUrl = positional.get(1);
                if (looksLikeRepository(maybeUrl)) {
                    return maybeUrl;
                }
            }
        } else {
            // clone, fetch, push, pull, ls-remote, archive
            // First positional is typically the URL (or remote name)
            for (String pos : positional) {
                if (looksLikeRepository(pos)) {
                    return pos;
                }
            }
        }
        
        return null;
    }
    
    private boolean looksLikeRepository(String arg) {
        return arg.contains("://") || arg.contains("@") ||
               arg.startsWith("/") || arg.matches("^[A-Za-z]:.*");
    }

    @Override
    public boolean isGitAvailable() {
        log.debug("Checking git availability");
        try {
            ProcessResult result = new ProcessExecutor()
                .command(config.gitExecutable(), "--version")
                .readOutput(true)
                .exitValueNormal()
                .execute();
            boolean available = result.getExitValue() == 0;
            log.info("Git available: {}", available);
            return available;
        } catch (Exception e) {
            log.debug("Git not available: {}", e.getMessage());
            return false;
        }
    }
    
    @Override
    public String getGitVersion() throws GitException {
        log.debug("Getting git version");
        try {
            ProcessResult result = new ProcessExecutor()
                .command(config.gitExecutable(), "--version")
                .readOutput(true)
                .exitValueNormal()
                .execute();
            
            String output = result.outputUTF8().trim();
            log.trace("Git version output: {}", output);
            
            String version;
            if (output.startsWith("git version ")) {
                version = output.substring("git version ".length()).split("\\s")[0];
            } else {
                version = output;
            }
            log.info("Git version: {}", version);
            return version;
            
        } catch (Exception e) {
            log.error("Failed to get git version: {}", e.getMessage());
            throw new GitExecutionException("Git executable not found: " + config.gitExecutable(),
                List.of(config.gitExecutable(), "--version"), e);
        }
    }
    
    public GitExecutorConfig config() {
        return config;
    }
    
    private static String truncate(String s, int maxLen) {
        if (s == null || s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "... (truncated)";
    }
}
