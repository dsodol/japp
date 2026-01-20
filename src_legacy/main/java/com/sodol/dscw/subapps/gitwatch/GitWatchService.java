package com.sodol.dscw.subapps.gitwatch;

import com.sodol.git_warp_drive.GitResult;
import com.sodol.git_warp_drive.Warp;
import com.sodol.git_warp_drive.command.AddCommand;
import com.sodol.git_warp_drive.command.CommitCommand;
import com.sodol.git_warp_drive.command.StatusCommand;
import com.sodol.git_warp_drive.exception.GitException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import com.sodol.dscw.ContentFrame;
import com.sodol.dscw.DSThread;

/**
 * Background service that polls git repositories and auto-commits changes.
 *
 * Runs on a daemon thread. Uses debounce logic to batch rapid edits.
 *
 * This service is decoupled from UI - it can run standalone for testing.
 */
public class GitWatchService {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final int BASE_LOOP_INTERVAL_MS = 1000;  // Check every 1 second
    private static final int STALE_LOCK_THRESHOLD_SECONDS = 30;
    private static final int MAX_CONSECUTIVE_FAILURES = 3;

    private final Warp warp;
    private final ContentFrame ownerFrame;

    // Watched repositories
    private final List<WatchedRepo> repos = new ArrayList<>();

    private Thread pollThread;
    private volatile boolean running = false;
    private volatile boolean globalPaused = false;

    // Per-repo runtime state
    private final Map<Path, RepoState> repoStates = new ConcurrentHashMap<>();

    // Operation log
    private final List<OpRecord> operationLog = new ArrayList<>();
    private Consumer<OpRecord> opListener;

    // Persistence - SQLite database
    private final GitWatchOpsDb db;

    // Activity callbacks for status bar (commit operations)
    private Runnable onActivityStart;
    private Runnable onActivityEnd;

    // Poll callbacks for frame indicator pulse
    private Runnable onPollStart;
    private Runnable onPollEnd;

    protected final  DateTimeFormatter dateTimeFormatter;

    /**
     * Constructor for test utilities that run outside app context.
     * Threads will use plain Thread instead of DSThread.
     */
    public GitWatchService(Warp warp, Path dbFile, DateTimeFormatter dateTimeFormatter) {
        this(warp, dbFile, null, dateTimeFormatter);
    }

    public GitWatchService(Warp warp, Path dbFile, ContentFrame ownerFrame, DateTimeFormatter dateTimeFormatter) {
        this.warp = warp;
        this.ownerFrame = ownerFrame;
        this.db = new GitWatchOpsDb(dbFile, dateTimeFormatter);
        this.dateTimeFormatter = dateTimeFormatter;
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    public void start() {
        if (running) return;
        running = true;

        if (ownerFrame != null) {
            pollThread = new DSThread(ownerFrame, this::pollLoop, "GitWatch-Poll");
        } else {
            // Test mode - use plain Thread
            pollThread = new Thread(this::pollLoop, "GitWatch-Poll");
            pollThread.setDaemon(true);
        }
        pollThread.start();

        log.info("GitWatchService started");
    }

    public void stop() {
        running = false;
        if (pollThread != null) {
            pollThread.interrupt();
            try {
                pollThread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (db != null) {
            db.close();
        }
        log.info("GitWatchService stopped");
    }

    public boolean isRunning() {
        return running;
    }

    // =========================================================================
    // Pause Control
    // =========================================================================

    public void setGlobalPaused(boolean paused) {
        this.globalPaused = paused;
        log.debug("Global pause: {}", paused);
    }

    public boolean isGlobalPaused() {
        return globalPaused;
    }

    // =========================================================================
    // Repository Management
    // =========================================================================

    public List<WatchedRepo> getRepos() {
        synchronized (repos) {
            return new ArrayList<>(repos);
        }
    }

    public void setRepos(List<WatchedRepo> newRepos) {
        synchronized (repos) {
            repos.clear();
            repos.addAll(newRepos);
        }
    }

    public void addRepo(WatchedRepo repo) {
        synchronized (repos) {
            boolean exists = false;
            for (int i = 0; i < repos.size(); i++) {
                if (repos.get(i).path().equals(repo.path())) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                repos.add(repo);
                log.debug("Added repo: {}", repo.name());
            }
        }
    }

    public void removeRepo(Path path) {
        synchronized (repos) {
            Iterator<WatchedRepo> it = repos.iterator();
            while (it.hasNext()) {
                WatchedRepo r = it.next();
                if (r.path().equals(path)) {
                    it.remove();
                    break;
                }
            }
        }
        repoStates.remove(path);
        log.debug("Removed repo: {}", path);
    }

    public void updateRepo(WatchedRepo updated) {
        synchronized (repos) {
            for (int i = 0; i < repos.size(); i++) {
                if (repos.get(i).path().equals(updated.path())) {
                    repos.set(i, updated);
                    log.debug("Updated repo: {}", updated.name());
                    break;
                }
            }
        }
    }

    // =========================================================================
    // Operation Log
    // =========================================================================

    public List<OpRecord> getOperationLog() {
        synchronized (operationLog) {
            return new ArrayList<>(operationLog);
        }
    }

    public void setOpListener(Consumer<OpRecord> listener) {
        this.opListener = listener;
    }

    public void setActivityCallbacks(Runnable onStart, Runnable onEnd) {
        this.onActivityStart = onStart;
        this.onActivityEnd = onEnd;
    }

    public void setPollCallbacks(Runnable onStart, Runnable onEnd) {
        this.onPollStart = onStart;
        this.onPollEnd = onEnd;
    }

    private void logOp(OpRecord op) {
        log.trace("logOp: Adding to memory log, type={}, files={}", op.type(), op.filePaths());
        synchronized (operationLog) {
            operationLog.add(op);
        }
        if (db != null) {
            db.insertOp(op);
        }
        if (opListener != null) {
            log.trace("logOp: Notifying listener");
            opListener.accept(op);
        }
    }

    public void clearOldOps(int retentionDays) {
        if (retentionDays <= 0) {
            log.warn("Invalid retentionDays: {}, skipping cleanup", retentionDays);
            return;
        }

        // Delete from database
        if (db != null) {
            db.deleteOldOps(retentionDays);
        }

        // Purge from memory
        LocalDate cutoff = LocalDate.now().minusDays(retentionDays);
        Instant cutoffInstant = cutoff.atStartOfDay(ZoneId.systemDefault()).toInstant();
        synchronized (operationLog) {
            Iterator<OpRecord> it = operationLog.iterator();
            while (it.hasNext()) {
                OpRecord op = it.next();
                if (op.timestamp().isBefore(cutoffInstant)) {
                    it.remove();
                }
            }
        }
    }

    // =========================================================================
    // Persistence - SQLite Database
    // =========================================================================

    /**
     * Load operations from the database.
     */
    public void loadOps(int retentionDays) {
        if (db == null) {
            log.debug("No database configured");
            return;
        }

        List<OpRecord> ops = db.loadOps(retentionDays);
        synchronized (operationLog) {
            operationLog.addAll(ops);
        }
    }

    // =========================================================================
    // Main Poll Loop
    // =========================================================================

    private void pollLoop() {
        while (running) {
            try {
                if (!globalPaused) {
                    List<WatchedRepo> snapshot;
                    synchronized (repos) {
                        snapshot = new ArrayList<>(repos);
                    }
                    for (int i = 0; i < snapshot.size(); i++) {
                        if (!running) break;
                        WatchedRepo repo = snapshot.get(i);
                        if (!repo.paused()) {
                            pollRepo(repo);
                        }
                    }
                }
                Thread.sleep(BASE_LOOP_INTERVAL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("Error in poll loop", e);
            }
        }
    }

    private void pollRepo(WatchedRepo repo) {

        RepoState state = repoStates.get(repo.path());
        if (state == null) {
            state = new RepoState();
            repoStates.put(repo.path(), state);
        }
        Instant now = Instant.now();

        // Check if enough time passed since last poll
        if (state.lastPollTime != null) {
            long elapsed = now.toEpochMilli() - state.lastPollTime.toEpochMilli();
            if (elapsed < repo.pollIntervalMs()) {
                // Not time to poll yet, but check debounce
                checkAndCommit(repo, state, now);
                return;
            }
        }
        state.lastPollTime = now;

        // Signal poll start
        if (onPollStart != null) onPollStart.run();

        // Get current status
        try {
            String statusCmd = "git status --porcelain -uall";
            state.lastStatusCommand = statusCmd;

            StatusCommand cmd = new StatusCommand();
            cmd.workingDirectory(repo.path());
            cmd.porcelain();
            cmd.untrackedFiles();

            GitResult result = warp.execute(cmd);

            // Signal poll end
            if (onPollEnd != null) onPollEnd.run();

            if (!result.isSuccess()) {
                log.error("Git status failed for {}: {}", repo.name(), result.stderr());
                return;
            }

            String status = result.stdout();
            int hash = status.hashCode();

            log.trace("{}: git status output [hash={}]: {}", repo.name(), hash,
                status.isBlank() ? "(empty)" : status.replace("\n", " | "));

            // Detect changes
            if (hash != state.lastStatusHash) {
                log.trace("{}: Change detected (old hash={}, new hash={})",
                    repo.name(), state.lastStatusHash, hash);
                state.lastStatusHash = hash;
                state.lastChangeTime = now;
                state.pendingCommit = !status.isBlank();
                state.lastStatus = status;
                log.trace("{}: pendingCommit={}", repo.name(), state.pendingCommit);
            }

            // Check debounce and commit
            checkAndCommit(repo, state, now);

        } catch (GitException e) {
            if (onPollEnd != null) onPollEnd.run();
            log.error("Git error for {}: {}", repo.name(), e.getMessage());
            logOp(OpRecord.error(repo.name(), e.getMessage(), List.of(state.lastStatusCommand)));
        }
    }

    private void checkAndCommit(WatchedRepo repo, RepoState state, Instant now) {
        if (!state.pendingCommit || state.lastChangeTime == null) {
            return;
        }

        long quietTime = now.toEpochMilli() - state.lastChangeTime.toEpochMilli();
        if (quietTime >= repo.debounceMs()) {
            log.trace("{}: Debounce complete ({}ms >= {}ms), triggering commit",
                repo.name(), quietTime, repo.debounceMs());
            doCommit(repo, state);
        } else {
            log.trace("{}: Waiting for debounce ({}ms < {}ms)",
                repo.name(), quietTime, repo.debounceMs());
        }
    }

    private void doCommit(WatchedRepo repo, RepoState state) {
        log.trace("{}: doCommit started, lastStatus: {}", repo.name(),
            state.lastStatus.replace("\n", " | "));

        List<String> commands = new ArrayList<>();
        commands.add(state.lastStatusCommand);  // Detection command

        try {
            if (onActivityStart != null) onActivityStart.run();

            // Parse files from status (full paths)
            List<String> filePaths = parseFilePaths(state.lastStatus);
            log.trace("{}: Parsed {} file paths: {}", repo.name(), filePaths.size(), filePaths);

            if (filePaths.isEmpty()) {
                log.trace("{}: No files to commit, aborting", repo.name());
                state.pendingCommit = false;
                if (onActivityEnd != null) onActivityEnd.run();
                return;
            }

            // Stage all
            String addCmd = "git add --all";
            commands.add(addCmd);
            log.trace("{}: Staging with: {}", repo.name(), addCmd);

            AddCommand add = new AddCommand();
            add.workingDirectory(repo.path());
            add.all();
            GitResult addResult = warp.execute(add);
            if (!addResult.isSuccess()) {
                throw new GitException("git add failed: " + addResult.stderr());
            }

            // Build operation record
            OpRecord.Builder opBuilder = OpRecord.commitBuilder(repo.name())
                .addFiles(filePaths);

            // Create commit message
            String commitMsg = opBuilder.build().getCommitMessage();
            String commitCmd = "git commit -m \"" + commitMsg + "\"";
            commands.add(commitCmd);
            log.trace("{}: Commit command: {}", repo.name(), commitCmd);

            // Add all commands to builder
            for (int i = 0; i < commands.size(); i++) {
                opBuilder.addCommand(commands.get(i));
            }

            // Commit
            CommitCommand commit = new CommitCommand();
            commit.workingDirectory(repo.path());
            commit.message(commitMsg);
            GitResult result = warp.execute(commit);

            if (onActivityEnd != null) onActivityEnd.run();

            if (result.isSuccess()) {
                // Reset failure counter on success
                state.consecutiveFailures = 0;
                state.lastError = "";

                OpRecord op = opBuilder.build();
                log.trace("{}: Commit succeeded, logging op with files: {}", repo.name(), op.filePaths());
                log.info("{}: Committed {} files", repo.name(), filePaths.size());
                logOp(op);
            } else {
                String err = result.stderr();
                log.trace("{}: Commit result: success=false, stderr={}", repo.name(), err);
                if (!err.contains("nothing to commit")) {
                    log.error("{}: Commit failed: {}", repo.name(), err);
                    logOp(OpRecord.error(repo.name(), err, commands));
                } else {
                    log.trace("{}: Nothing to commit, skipping op log", repo.name());
                }
            }

            // Reset state
            state.pendingCommit = false;
            state.lastStatusHash = 0;  // Reset to detect fresh state
            state.lastStatus = "";
            log.trace("{}: State reset", repo.name());

        } catch (GitException e) {
            String errorMsg = e.getMessage();

            // Try to recover from stale lock
            if (tryRecoverFromLock(repo.path(), errorMsg)) {
                // Lock deleted, retry immediately
                if (onActivityEnd != null) onActivityEnd.run();
                doCommit(repo, state);
                return;
            }

            state.consecutiveFailures++;
            state.lastError = errorMsg;
            log.error("{}: Git operation failed (attempt {}): {}",
                repo.name(), state.consecutiveFailures, errorMsg);
            logOp(OpRecord.error(repo.name(), errorMsg, commands));

            if (state.consecutiveFailures >= MAX_CONSECUTIVE_FAILURES) {
                autoPauseRepo(repo.path());
            }

            state.pendingCommit = false;
            if (onActivityEnd != null) onActivityEnd.run();
        }
    }

    private List<String> parseFilePaths(String status) {
        List<String> paths = new ArrayList<>();
        if (status == null || status.isBlank()) {
            log.trace("parseFilePaths: status is null or blank");
            return paths;
        }

        String[] lines = status.split("\n");
        log.trace("parseFilePaths: Processing {} lines", lines.length);

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.length() >= 4) {
                // First 2 chars: index/worktree status, char 3: space, char 4+: path
                char indexStatus = line.charAt(0);
                char worktreeStatus = line.charAt(1);
                String path = line.substring(3).trim();
                log.trace("parseFilePaths: [{}{}] '{}' (len={})",
                    indexStatus, worktreeStatus, path, line.length());
                paths.add(path);
            } else {
                log.trace("parseFilePaths: Skipping short line (len={}): '{}'",
                    line.length(), line);
            }
        }
        return paths;
    }

    // =========================================================================
    // Per-Repo Runtime State
    // =========================================================================

    private static class RepoState {
        Instant lastPollTime;
        Instant lastChangeTime;
        int lastStatusHash;
        String lastStatus = "";
        String lastStatusCommand = "";
        boolean pendingCommit;
        int consecutiveFailures = 0;
        String lastError = "";
    }

    // =========================================================================
    // Lock Recovery
    // =========================================================================

    /**
     * Attempt to recover from stale index.lock file.
     * Returns true if lock was deleted and operation should be retried.
     */
    private boolean tryRecoverFromLock(Path repoPath, String errorMessage) {
        if (!errorMessage.contains("index.lock")) {
            return false;
        }

        Path lockFile = repoPath.resolve(".git/index.lock");
        if (!Files.exists(lockFile)) {
            return false;
        }

        try {
            Instant lastModified = Files.getLastModifiedTime(lockFile).toInstant();
            long ageSeconds = Duration.between(lastModified, Instant.now()).toSeconds();

            if (ageSeconds > STALE_LOCK_THRESHOLD_SECONDS) {
                Files.delete(lockFile);
                log.warn("{}: Deleted stale index.lock (age: {}s)", repoPath, ageSeconds);
                return true;  // Retry immediately
            } else {
                log.debug("{}: index.lock exists but is fresh ({}s old), waiting", repoPath, ageSeconds);
            }
        } catch (IOException e) {
            log.error("Failed to check/delete lock file: {}", e.getMessage());
        }
        return false;
    }

    // =========================================================================
    // Auto-Pause
    // =========================================================================

    private void autoPauseRepo(Path repoPath) {
        synchronized (repos) {
            for (int i = 0; i < repos.size(); i++) {
                WatchedRepo r = repos.get(i);
                if (r.path().equals(repoPath)) {
                    repos.set(i, r.withPaused(true));
                    log.error("{}: Auto-paused after {} consecutive failures", r.name(), MAX_CONSECUTIVE_FAILURES);
                    break;
                }
            }
        }
    }
}
