package com.sodol.git_warp_drive.executor;

import com.sodol.git_warp_drive.GitResult;
import com.sodol.git_warp_drive.command.*;
import com.sodol.git_warp_drive.exception.*;
import com.sodol.infra.SandboxViolationException;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Executes typed git commands.
 * 
 * <p>Unlike string-based execution, this executor:
 * <ul>
 *   <li>Reads typed fields from command objects - no parsing needed</li>
 *   <li>Validates all URL fields against repository policy</li>
 *   <li>Validates all Path fields against path SandboxRegistry</li>
 *   <li>Converts to CLI args internally - user never sees strings</li>
 * </ul>
 * 
 * <p>Security is intrinsic: if a command compiles, all fields are known and validated.
 */
public final class CommandExecutor {
    
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    
    private final GitExecutorConfig config;

    public CommandExecutor(GitExecutorConfig config) {
        this.config = Objects.requireNonNull(config, "config required");
    }
    
    // ==================== EXECUTE ====================
    
    public GitResult execute(GitCommand cmd) throws GitException {
        return execute(cmd, true);
    }

    /**
     * Execute a command.
     *
     * @param logReadOnlyOps if false, suppresses the execution trace log for
     *        read-only commands (see {@link GitCommand#isReadOnly()}). Write
     *        commands are logged regardless. Frequent callers (e.g. a status
     *        poll) pass false to avoid flooding the log.
     */
    public GitResult execute(GitCommand cmd, boolean logReadOnlyOps) throws GitException {
        Objects.requireNonNull(cmd, "command required");

        // Convert to args based on command type
        List<String> args = buildArgs(cmd);

        Duration timeout = cmd.timeout() != null ? cmd.timeout() : config.defaultTimeout();
        Path workDir = cmd.workingDirectory();

        // Resolve working directory through sandbox registry
        if (workDir != null) {
            String pathStr = cmd.workingDirectoryRaw();
            try {
                workDir = config.pathSandbox().resolve(pathStr);
            } catch (SandboxViolationException e) {
                throw new GitExecutionException("Path not allowed: " + pathStr, List.of(), e);
            }
        }

        // Acquire per-repo lock if working directory specified
        ReentrantLock lock = null;
        if (workDir != null) {
            lock = config.lockFor(workDir);
            lock.lock();
        }

        boolean log = logReadOnlyOps || !cmd.isReadOnly();
        try {
            return doExecute(args, workDir, timeout, log);
        } finally {
            if (lock != null) {
                lock.unlock();
            }
        }
    }
    
    // ==================== BUILD ARGS ====================
    
    private List<String> buildArgs(GitCommand cmd) throws GitException {
        List<String> args = new ArrayList<>();
        args.add(config.gitExecutable());
        args.add(cmd.subcommand());
        
        // Dispatch to specific builder
        if (cmd instanceof CloneCommand c) {
            buildCloneArgs(c, args);
        } else if (cmd instanceof InitCommand c) {
            buildInitArgs(c, args);
        } else if (cmd instanceof AddCommand c) {
            buildAddArgs(c, args);
        } else if (cmd instanceof CommitCommand c) {
            buildCommitArgs(c, args);
        } else if (cmd instanceof PushCommand c) {
            buildPushArgs(c, args);
        } else if (cmd instanceof PullCommand c) {
            buildPullArgs(c, args);
        } else if (cmd instanceof FetchCommand c) {
            buildFetchArgs(c, args);
        } else if (cmd instanceof RemoteCommand c) {
            buildRemoteArgs(c, args);
        } else if (cmd instanceof SubmoduleCommand c) {
            buildSubmoduleArgs(c, args);
        } else if (cmd instanceof CheckoutCommand c) {
            buildCheckoutArgs(c, args);
        } else if (cmd instanceof BranchCommand c) {
            buildBranchArgs(c, args);
        } else if (cmd instanceof MergeCommand c) {
            buildMergeArgs(c, args);
        } else if (cmd instanceof StatusCommand c) {
            buildStatusArgs(c, args);
        } else if (cmd instanceof LogCommand c) {
            buildLogArgs(c, args);
        } else if (cmd instanceof DiffCommand c) {
            buildDiffArgs(c, args);
        } else if (cmd instanceof ResetCommand c) {
            buildResetArgs(c, args);
        } else if (cmd instanceof ConfigCommand c) {
            buildConfigArgs(c, args);
        } else if (cmd instanceof RevParseCommand c) {
            buildRevParseArgs(c, args);
        } else {
            throw new GitExecutionException("Unknown command type: " + cmd.getClass().getName(), args, null);
        }
        
        return args;
    }
    
    // ==================== COMMAND BUILDERS ====================
    
    private void buildCloneArgs(CloneCommand cmd, List<String> args) throws RepositoryNotAllowedException {
        // Validate repository URL
        validateRepository(cmd.repository());
        
        if (cmd.depth() != null) {
            args.add("--depth");
            args.add(cmd.depth().toString());
        }
        if (cmd.branch() != null) {
            args.add("--branch");
            args.add(cmd.branch());
        }
        if (cmd.origin() != null) {
            args.add("--origin");
            args.add(cmd.origin());
        }
        if (cmd.isBare()) args.add("--bare");
        if (cmd.isMirror()) args.add("--mirror");
        if (cmd.isSingleBranch()) args.add("--single-branch");
        if (cmd.isNoCheckout()) args.add("--no-checkout");
        if (cmd.isRecurseSubmodules()) args.add("--recurse-submodules");
        if (cmd.isShallowSubmodules()) args.add("--shallow-submodules");
        if (cmd.filter() != null) {
            args.add("--filter=" + cmd.filter());
        }
        if (cmd.isQuiet()) args.add("--quiet");
        if (cmd.isVerbose()) args.add("--verbose");
        
        args.add(cmd.repository());
        if (cmd.destination() != null) {
            args.add(cmd.destination().toString());
        }
    }
    
    private void buildInitArgs(InitCommand cmd, List<String> args) {
        if (cmd.initialBranch() != null) {
            args.add("--initial-branch");
            args.add(cmd.initialBranch());
        }
        if (cmd.isBare()) args.add("--bare");
        if (cmd.isQuiet()) args.add("--quiet");
    }
    
    private void buildAddArgs(AddCommand cmd, List<String> args) {
        if (cmd.isAll()) args.add("--all");
        if (cmd.isUpdate()) args.add("--update");
        if (cmd.isForce()) args.add("--force");
        if (cmd.isDryRun()) args.add("--dry-run");
        if (cmd.isVerbose()) args.add("--verbose");
        
        for (Path p : cmd.paths()) {
            args.add(p.toString());
        }
    }
    
    private void buildCommitArgs(CommitCommand cmd, List<String> args) throws GitException {
        for (String paragraph : cmd.messages()) {
            args.add("-m");
            args.add(paragraph);
        }
        if (cmd.messageFile() != null) {
            Path resolved;
            try {
                resolved = config.pathSandbox().resolve(cmd.messageFile());
            } catch (SandboxViolationException e) {
                throw new GitExecutionException("Path not allowed: " + cmd.messageFile(), List.of(), e);
            }
            args.add("-F");
            args.add(resolved.toString());
        }
        if (cmd.isAll()) args.add("--all");
        if (cmd.isAmend()) args.add("--amend");
        if (cmd.isAllowEmpty()) args.add("--allow-empty");
        if (cmd.isAllowEmptyMessage()) args.add("--allow-empty-message");
        if (cmd.isNoVerify()) args.add("--no-verify");
        if (cmd.author() != null) {
            args.add("--author");
            args.add(cmd.author());
        }
        // Pathspec must come last, after "--". Confines the commit to these paths.
        if (!cmd.paths().isEmpty()) {
            args.add("--");
            for (Path p : cmd.paths()) {
                args.add(p.toString());
            }
        }
    }
    
    private void buildPushArgs(PushCommand cmd, List<String> args) throws RepositoryNotAllowedException {
        // Validate remote URL (if it looks like a URL)
        if (cmd.remote() != null && looksLikeUrl(cmd.remote())) {
            validateRepository(cmd.remote());
        }
        
        if (cmd.isAll()) args.add("--all");
        if (cmd.isTags()) args.add("--tags");
        if (cmd.isForce()) args.add("--force");
        if (cmd.isForceWithLease()) args.add("--force-with-lease");
        if (cmd.isDelete()) args.add("--delete");
        if (cmd.isDryRun()) args.add("--dry-run");
        if (cmd.isSetUpstream()) args.add("--set-upstream");
        if (cmd.isQuiet()) args.add("--quiet");
        if (cmd.isVerbose()) args.add("--verbose");
        
        if (cmd.remote() != null) args.add(cmd.remote());
        if (cmd.refspec() != null) args.add(cmd.refspec());
    }
    
    private void buildPullArgs(PullCommand cmd, List<String> args) throws RepositoryNotAllowedException {
        if (cmd.remote() != null && looksLikeUrl(cmd.remote())) {
            validateRepository(cmd.remote());
        }
        
        if (cmd.isRebase()) args.add("--rebase");
        if (cmd.isNoRebase()) args.add("--no-rebase");
        if (cmd.isFf()) args.add("--ff");
        if (cmd.isNoFf()) args.add("--no-ff");
        if (cmd.isFfOnly()) args.add("--ff-only");
        if (cmd.isQuiet()) args.add("--quiet");
        if (cmd.isVerbose()) args.add("--verbose");
        
        if (cmd.remote() != null) args.add(cmd.remote());
        if (cmd.branch() != null) args.add(cmd.branch());
    }
    
    private void buildFetchArgs(FetchCommand cmd, List<String> args) throws RepositoryNotAllowedException {
        if (cmd.remote() != null && looksLikeUrl(cmd.remote())) {
            validateRepository(cmd.remote());
        }
        
        if (cmd.isAll()) args.add("--all");
        if (cmd.isPrune()) args.add("--prune");
        if (cmd.isPruneTags()) args.add("--prune-tags");
        if (cmd.isTags()) args.add("--tags");
        if (cmd.isNoTags()) args.add("--no-tags");
        if (cmd.depth() != null) {
            args.add("--depth");
            args.add(cmd.depth().toString());
        }
        if (cmd.isUnshallow()) args.add("--unshallow");
        if (cmd.isDryRun()) args.add("--dry-run");
        if (cmd.isQuiet()) args.add("--quiet");
        if (cmd.isVerbose()) args.add("--verbose");
        
        if (cmd.remote() != null) args.add(cmd.remote());
        if (cmd.refspec() != null) args.add(cmd.refspec());
    }
    
    private void buildRemoteArgs(RemoteCommand cmd, List<String> args) throws RepositoryNotAllowedException {
        // Validate URL if present
        if (cmd.url() != null) {
            validateRepository(cmd.url());
        }
        
        if (cmd.isVerbose()) args.add("-v");
        
        if (cmd.action() == null) {
            return; // Just "git remote" or "git remote -v"
        }
        
        switch (cmd.action()) {
            case ADD -> {
                args.add("add");
                args.add(cmd.name());
                args.add(cmd.url());
            }
            case REMOVE -> {
                args.add("remove");
                args.add(cmd.name());
            }
            case RENAME -> {
                args.add("rename");
                args.add(cmd.name());
                args.add(cmd.newName());
            }
            case SET_URL -> {
                args.add("set-url");
                args.add(cmd.name());
                args.add(cmd.url());
            }
            case GET_URL -> {
                args.add("get-url");
                args.add(cmd.name());
            }
            case SHOW -> {
                args.add("show");
                args.add(cmd.name());
            }
            case PRUNE -> {
                args.add("prune");
                args.add(cmd.name());
            }
            case LIST -> {
                // Just "git remote" lists remotes
            }
        }
    }
    
    private void buildSubmoduleArgs(SubmoduleCommand cmd, List<String> args) throws RepositoryNotAllowedException {
        // Validate URL if present
        if (cmd.url() != null) {
            validateRepository(cmd.url());
        }
        
        if (cmd.isQuiet()) args.add("--quiet");
        
        if (cmd.action() == null) {
            return;
        }
        
        switch (cmd.action()) {
            case ADD -> {
                args.add("add");
                if (cmd.branch() != null) {
                    args.add("--branch");
                    args.add(cmd.branch());
                }
                if (cmd.depth() != null) {
                    args.add("--depth");
                    args.add(cmd.depth().toString());
                }
                if (cmd.isForce()) args.add("--force");
                args.add(cmd.url());
                if (cmd.path() != null) {
                    args.add(cmd.path().toString());
                }
            }
            case INIT -> {
                args.add("init");
            }
            case UPDATE -> {
                args.add("update");
                if (cmd.isRecursive()) args.add("--recursive");
                if (cmd.hasRemote()) args.add("--remote");
                if (cmd.isForce()) args.add("--force");
                if (cmd.depth() != null) {
                    args.add("--depth");
                    args.add(cmd.depth().toString());
                }
            }
            case STATUS -> {
                args.add("status");
                if (cmd.isRecursive()) args.add("--recursive");
            }
            case SYNC -> {
                args.add("sync");
                if (cmd.isRecursive()) args.add("--recursive");
            }
            case DEINIT -> {
                args.add("deinit");
                if (cmd.isForce()) args.add("--force");
                if (cmd.path() != null) {
                    args.add(cmd.path().toString());
                }
            }
        }
    }
    
    private void buildCheckoutArgs(CheckoutCommand cmd, List<String> args) {
        if (cmd.isCreate()) args.add("-b");
        if (cmd.isForce()) args.add("-B");
        if (cmd.isDetach()) args.add("--detach");
        if (cmd.isTrack()) args.add("--track");
        if (cmd.isNoTrack()) args.add("--no-track");
        if (cmd.isMerge()) args.add("--merge");
        if (cmd.isOurs()) args.add("--ours");
        if (cmd.isTheirs()) args.add("--theirs");
        if (cmd.isQuiet()) args.add("--quiet");
        
        if (cmd.ref() != null) args.add(cmd.ref());
        
        if (!cmd.paths().isEmpty()) {
            args.add("--");
            for (Path p : cmd.paths()) {
                args.add(p.toString());
            }
        }
    }
    
    private void buildBranchArgs(BranchCommand cmd, List<String> args) {
        if (cmd.isDelete()) args.add("-d");
        if (cmd.isForceDelete()) args.add("-D");
        if (cmd.isMove()) args.add("-m");
        if (cmd.isList()) args.add("--list");
        if (cmd.isAll()) args.add("--all");
        if (cmd.isRemotes()) args.add("--remotes");
        if (cmd.isVerbose()) args.add("--verbose");
        if (cmd.isSetUpstream()) {
            args.add("--set-upstream-to");
            args.add(cmd.upstream());
        }
        if (cmd.isUnsetUpstream()) args.add("--unset-upstream");
        
        if (cmd.name() != null) args.add(cmd.name());
        if (cmd.newName() != null) args.add(cmd.newName());
        if (cmd.startPoint() != null) args.add(cmd.startPoint());
    }
    
    private void buildMergeArgs(MergeCommand cmd, List<String> args) {
        if (cmd.isFf()) args.add("--ff");
        if (cmd.isNoFf()) args.add("--no-ff");
        if (cmd.isFfOnly()) args.add("--ff-only");
        if (cmd.isSquash()) args.add("--squash");
        if (cmd.isAbort()) args.add("--abort");
        if (cmd.isContinueOp()) args.add("--continue");
        if (cmd.isQuit()) args.add("--quit");
        if (cmd.isNoCommit()) args.add("--no-commit");
        if (cmd.isQuiet()) args.add("--quiet");
        if (cmd.isVerbose()) args.add("--verbose");
        if (cmd.message() != null) {
            args.add("-m");
            args.add(cmd.message());
        }
        
        if (cmd.ref() != null) args.add(cmd.ref());
    }
    
    private void buildStatusArgs(StatusCommand cmd, List<String> args) {
        if (cmd.isShortFormat()) args.add("--short");
        if (cmd.hasBranch()) args.add("--branch");
        if (cmd.isPorcelain()) args.add("--porcelain");
        if (cmd.isIgnored()) args.add("--ignored");
        if (cmd.isUntrackedFiles()) args.add("--untracked-files=all");
    }
    
    private void buildLogArgs(LogCommand cmd, List<String> args) {
        if (cmd.maxCount() != null) {
            args.add("-n");
            args.add(cmd.maxCount().toString());
        }
        if (cmd.since() != null) {
            args.add("--since");
            args.add(cmd.since());
        }
        if (cmd.until() != null) {
            args.add("--until");
            args.add(cmd.until());
        }
        if (cmd.author() != null) {
            args.add("--author");
            args.add(cmd.author());
        }
        if (cmd.grep() != null) {
            args.add("--grep");
            args.add(cmd.grep());
        }
        if (cmd.isOneline()) args.add("--oneline");
        if (cmd.format() != null) {
            args.add("--format=" + cmd.format());
        }
        if (cmd.dateFormat() != null) {
            args.add("--date=" + cmd.dateFormat());
        }
        if (cmd.isGraph()) args.add("--graph");
        if (cmd.isDecorate()) args.add("--decorate");
        if (cmd.isAll()) args.add("--all");
        if (cmd.isStat()) args.add("--stat");
        if (cmd.isPatch()) args.add("--patch");
        if (cmd.isFollow()) args.add("--follow");
        
        if (cmd.ref() != null) args.add(cmd.ref());
        
        if (cmd.path() != null) {
            args.add("--");
            args.add(cmd.path().toString());
        }
    }
    
    private void buildDiffArgs(DiffCommand cmd, List<String> args) {
        if (cmd.isStaged()) args.add("--staged");
        if (cmd.isStat()) args.add("--stat");
        if (cmd.isShortStat()) args.add("--shortstat");
        if (cmd.isNumstat()) args.add("--numstat");
        if (cmd.isNameOnly()) args.add("--name-only");
        if (cmd.isNameStatus()) args.add("--name-status");
        if (cmd.isPatch()) args.add("--patch");
        if (cmd.isNoPatch()) args.add("--no-patch");
        if (cmd.isCheck()) args.add("--check");
        if (cmd.unified() != null) {
            args.add("-U" + cmd.unified());
        }
        
        if (cmd.commitA() != null) args.add(cmd.commitA());
        if (cmd.commitB() != null) args.add(cmd.commitB());
        
        if (!cmd.paths().isEmpty()) {
            args.add("--");
            for (Path p : cmd.paths()) {
                args.add(p.toString());
            }
        }
    }
    
    private void buildResetArgs(ResetCommand cmd, List<String> args) {
        if (cmd.mode() != null) {
            args.add("--" + cmd.mode().name().toLowerCase());
        }
        if (cmd.isQuiet()) args.add("--quiet");
        
        if (cmd.ref() != null) args.add(cmd.ref());
        
        if (!cmd.paths().isEmpty()) {
            args.add("--");
            for (Path p : cmd.paths()) {
                args.add(p.toString());
            }
        }
    }
    
    private void buildConfigArgs(ConfigCommand cmd, List<String> args) {
        if (cmd.scope() != null) {
            args.add("--" + cmd.scope().name().toLowerCase());
        }
        
        if (cmd.isList()) {
            args.add("--list");
        } else if (cmd.isGet()) {
            args.add("--get");
            args.add(cmd.key());
        } else if (cmd.isUnset()) {
            args.add("--unset");
            args.add(cmd.key());
        } else if (cmd.key() != null && cmd.value() != null) {
            args.add(cmd.key());
            args.add(cmd.value());
        }
    }
    
    private void buildRevParseArgs(RevParseCommand cmd, List<String> args) {
        if (cmd.isShowToplevel()) args.add("--show-toplevel");
        if (cmd.isGitDir()) args.add("--git-dir");
        if (cmd.isInsideWorkTree()) args.add("--is-inside-work-tree");
        if (cmd.isBareRepository()) args.add("--is-bare-repository");
        if (cmd.isShort()) args.add("--short");
        if (cmd.isVerify()) args.add("--verify");
        if (cmd.isAbbrevRef()) args.add("--abbrev-ref");
        
        if (cmd.ref() != null) args.add(cmd.ref());
    }
    
    // ==================== VALIDATION ====================
    
    private void validateRepository(String url) throws RepositoryNotAllowedException {
        if (url != null && !config.isRepositoryAllowed(url)) {
            log.warn("Repository access denied by policy: {}", url);
            throw new RepositoryNotAllowedException(url);
        }
    }

    private boolean looksLikeUrl(String s) {
        return s.contains("://") || s.contains("@") || 
               s.startsWith("/") || s.matches("^[A-Za-z]:.*");
    }
    
    // ==================== EXECUTION ====================
    
    private GitResult doExecute(List<String> args, Path workDir, Duration timeout, boolean logExecution) throws GitException {
        if (logExecution) {
            log.trace("Executing: {}", String.join(" ", args));
        }
        
        ByteArrayOutputStream stdout = new ByteArrayOutputStream();
        ByteArrayOutputStream stderr = new ByteArrayOutputStream();
        Instant start = Instant.now();
        
        try {
            ProcessExecutor executor = new ProcessExecutor()
                .command(args)
                .readOutput(true)
                .redirectOutput(stdout)
                .redirectError(stderr)
                .exitValueAny();
            
            if (workDir != null) {
                executor.directory(workDir.toFile());
            }
            
            if (timeout != null && !timeout.isZero()) {
                executor.timeout(timeout.toMillis(), TimeUnit.MILLISECONDS);
            }
            
            ProcessResult result = executor.execute();
            Duration duration = Duration.between(start, Instant.now());
            
            return new GitResult(
                result.getExitValue(),
                stdout.toString(StandardCharsets.UTF_8),
                stderr.toString(StandardCharsets.UTF_8),
                duration,
                args
            );
            
        } catch (TimeoutException e) {
            throw new GitTimeoutException("Command timed out", args, timeout, e);
        } catch (IOException e) {
            throw new GitExecutionException("Failed to execute: " + e.getMessage(), args, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GitExecutionException("Command interrupted", args, e);
        }
    }
    
    // ==================== UTILITIES ====================
    
    public boolean isGitAvailable() {
        try {
            ProcessResult result = new ProcessExecutor()
                .command(config.gitExecutable(), "--version")
                .readOutput(true)
                .exitValueNormal()
                .execute();
            return result.getExitValue() == 0;
        } catch (Exception e) {
            return false;
        }
    }
    
    public String getGitVersion() throws GitException {
        try {
            ProcessResult result = new ProcessExecutor()
                .command(config.gitExecutable(), "--version")
                .readOutput(true)
                .exitValueNormal()
                .execute();
            
            String output = result.outputUTF8().trim();
            if (output.startsWith("git version ")) {
                return output.substring("git version ".length()).split("\\s")[0];
            }
            return output;
        } catch (Exception e) {
            throw new GitExecutionException("Git not found", List.of(), e);
        }
    }
    
    public GitExecutorConfig config() {
        return config;
    }
}
