package com.sodol.japp.subapps.dir_sync;

import com.sodol.japp.core.DSThread;
import com.sodol.japp.core.Subapp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * The running half of a sync job: one thread that watches the source tree and copies changes into
 * the destination.
 *
 * <p><b>Why a full scan and a watcher.</b> The watcher alone is not enough. It says nothing about
 * what changed while the job was stopped, and the operating system drops events when a burst is
 * too large, reporting only that it did. So the job scans the whole tree once on start, then
 * follows events, and falls back to another scan whenever an overflow is reported or a new
 * subdirectory appears.
 *
 * <p><b>Why a quiet period.</b> Saving a file produces several events and a brief window where
 * the file cannot be read at all. Each path waits out a short delay before being copied, and a
 * failed copy is retried once.
 *
 * <p><b>When deletions happen.</b> Only if the job is configured for them, and never during the
 * first scan after a start. That first scan cannot tell a file deleted from the source apart from
 * a file that only ever existed in the destination, so it declines to guess.
 */
public class DirSyncJob {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** How long a changed path sits still before being copied. Covers an editor's write burst. */
    private static final long QUIET_PERIOD_MS = 400;

    /** Watch poll timeout. Also the upper bound on how long stopping takes to take effect. */
    private static final long POLL_MS = 200;

    /** Copy retry delay, for a file still held open by whoever is writing it. */
    private static final long RETRY_DELAY_MS = 200;

    /**
     * Timestamp slack when deciding whether a file changed. Filesystems disagree about
     * granularity, and a one-second difference across a copy is not evidence of an edit.
     */
    private static final long TIMESTAMP_TOLERANCE_MS = 2000;

    public enum State { STOPPED, RUNNING, FAILED }

    private final DirSyncJobCfg cfg;
    private final Subapp owner;
    private final Runnable onChanged;

    private volatile State state = State.STOPPED;
    private volatile String status = "";
    private volatile long copiedCount;
    private volatile long deletedCount;
    private volatile long errorCount;

    private volatile boolean stopRequested;
    private volatile boolean rescanRequested;

    private DSThread thread;
    private WatchService watcher;

    private final Map<WatchKey, Path> watchedDirs = new HashMap<>();
    private final Map<Path, Long> pending = new HashMap<>();

    private Path fromRoot;
    private Path toRoot;
    private List<PathMatcher> excludeMatchers = new ArrayList<>();

    /** Deletions stay off until the first full scan is behind us. See the class comment. */
    private boolean deletionsAllowed;

    public DirSyncJob(DirSyncJobCfg cfg, Subapp owner, Runnable onChanged) {
        this.cfg = cfg;
        this.owner = owner;
        this.onChanged = onChanged;
    }

    // =========================================================================
    // Control
    // =========================================================================

    public synchronized void start() {
        if (state == State.RUNNING) {
            return;
        }
        String problem = validate(cfg);
        if (problem != null) {
            state = State.FAILED;
            status = problem;
            log.warn("DirSync job '{}' cannot start: {}", cfg.getName(), problem);
            notifyChanged();
            return;
        }

        stopRequested = false;
        rescanRequested = false;
        deletionsAllowed = false;
        copiedCount = 0;
        deletedCount = 0;
        errorCount = 0;
        state = State.RUNNING;
        status = "starting";

        thread = new DSThread(owner, this::run, "DirSync " + cfg.getName());
        thread.start();
        log.info("DirSync job '{}' started: {} -> {}", cfg.getName(), cfg.getFrom(), cfg.getTo());
        notifyChanged();
    }

    /**
     * Ask the thread to finish. Closing the watch service is what wakes it, so this returns
     * immediately rather than joining — it is called from the UI thread.
     */
    public synchronized void stop() {
        if (state != State.RUNNING) {
            return;
        }
        stopRequested = true;
        closeWatcher();
        state = State.STOPPED;
        status = "stopped";
        log.info("DirSync job '{}' stopped after {} copies, {} deletions, {} errors",
                cfg.getName(), copiedCount, deletedCount, errorCount);
        notifyChanged();
    }

    /** Force a full comparison of the two trees on the next loop pass. */
    public void requestRescan() {
        rescanRequested = true;
    }

    // =========================================================================
    // State for the UI
    // =========================================================================

    public DirSyncJobCfg getCfg() {
        return cfg;
    }

    public State getState() {
        return state;
    }

    public boolean isRunning() {
        return state == State.RUNNING;
    }

    public String getStatus() {
        return status;
    }

    public long getCopiedCount() {
        return copiedCount;
    }

    public long getDeletedCount() {
        return deletedCount;
    }

    public long getErrorCount() {
        return errorCount;
    }

    /**
     * Reject a job that cannot work, before any file is touched.
     *
     * <p>The containment checks are the important ones. A destination inside the source copies
     * its own output back into the tree it is watching, and does not stop.
     *
     * @return a message describing the problem, or null if the job is sound
     */
    public static String validate(DirSyncJobCfg cfg) {
        if (cfg.getFrom() == null || cfg.getTo() == null) {
            return "Both source and destination must be set";
        }
        Path from = cfg.getFrom().toAbsolutePath().normalize();
        Path to = cfg.getTo().toAbsolutePath().normalize();

        if (!Files.isDirectory(from)) {
            return "Source is not an existing directory: " + from;
        }
        if (from.equals(to)) {
            return "Source and destination are the same directory";
        }
        if (to.startsWith(from)) {
            return "Destination sits inside the source, which would copy into itself";
        }
        if (from.startsWith(to)) {
            return "Source sits inside the destination";
        }
        return null;
    }

    // =========================================================================
    // The watching thread
    // =========================================================================

    private void run() {
        try {
            fromRoot = cfg.getFrom().toAbsolutePath().normalize();
            toRoot = cfg.getTo().toAbsolutePath().normalize();
            excludeMatchers = compileExcludes(cfg.getExcludes());
            Files.createDirectories(toRoot);

            watcher = FileSystems.getDefault().newWatchService();
            registerTree(fromRoot);

            setStatus("initial scan");
            reconcile();
            deletionsAllowed = true;
            setStatus("watching");

            while (!stopRequested) {
                WatchKey key = watcher.poll(POLL_MS, TimeUnit.MILLISECONDS);
                if (key != null) {
                    drainKey(key);
                }
                flushPending();
                if (rescanRequested && !stopRequested) {
                    rescanRequested = false;
                    setStatus("rescanning");
                    reconcile();
                    setStatus("watching");
                }
            }
        } catch (ClosedWatchServiceException | InterruptedException e) {
            log.debug("DirSync job '{}' watch loop ended", cfg.getName());
        } catch (Exception e) {
            state = State.FAILED;
            setStatus("failed: " + e.getMessage());
            log.error("DirSync job '{}' failed: {}", cfg.getName(), e.getMessage(), e);
        } finally {
            closeWatcher();
            watchedDirs.clear();
            pending.clear();
            if (state == State.RUNNING) {
                state = State.STOPPED;
                setStatus("stopped");
            }
            notifyChanged();
        }
    }

    /**
     * Turn one batch of watch events into work. A new subdirectory is registered and triggers a
     * rescan, because anything created inside it before the registration produced no event.
     */
    private void drainKey(WatchKey key) {
        Path dir = watchedDirs.get(key);
        for (WatchEvent<?> event : key.pollEvents()) {
            if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                log.debug("DirSync job '{}' lost events, scheduling a rescan", cfg.getName());
                rescanRequested = true;
                continue;
            }
            if (dir == null) {
                continue;
            }
            Path child = dir.resolve((Path) event.context());
            if (isExcluded(child)) {
                continue;
            }

            if (event.kind() == StandardWatchEventKinds.ENTRY_DELETE) {
                pending.remove(child);
                handleDelete(child);
            } else if (Files.isDirectory(child)) {
                registerTree(child);
                rescanRequested = true;
            } else {
                pending.put(child, System.currentTimeMillis() + QUIET_PERIOD_MS);
            }
        }

        if (!key.reset()) {
            watchedDirs.remove(key);
        }
    }

    /** Copy every pending path whose quiet period has elapsed. */
    private void flushPending() {
        if (pending.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<Path, Long>> it = pending.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Path, Long> entry = it.next();
            if (entry.getValue() <= now) {
                it.remove();
                copyOne(entry.getKey());
            }
        }
    }

    // =========================================================================
    // Copying
    // =========================================================================

    /** Walk the source and copy anything missing or changed, then optionally prune the destination. */
    private void reconcile() throws IOException {
        Files.walkFileTree(fromRoot, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(fromRoot) && isExcluded(dir)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (stopRequested) {
                    return FileVisitResult.TERMINATE;
                }
                if (!isExcluded(file)) {
                    copyOne(file);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) {
                log.warn("DirSync job '{}' cannot read {}: {}", cfg.getName(), file, e.getMessage());
                errorCount++;
                return FileVisitResult.CONTINUE;
            }
        });

        if (deletionsAllowed && cfg.isDeleteExtraneous() && !stopRequested) {
            pruneDestination();
        }
        notifyChanged();
    }

    private void copyOne(Path src) {
        Path dest = destinationFor(src);
        if (dest == null) {
            return;
        }
        try {
            if (!Files.isRegularFile(src) || !needsCopy(src, dest)) {
                return;
            }
            Files.createDirectories(dest.getParent());
            copyWithRetry(src, dest);
            copiedCount++;
            log.trace("DirSync '{}' copied {} to {}", cfg.getName(), src, dest);
            notifyChanged();
        } catch (Exception e) {
            errorCount++;
            log.warn("DirSync '{}' failed to copy {}: {}", cfg.getName(), src, e.getMessage());
            notifyChanged();
        }
    }

    /**
     * Copy, and on failure wait a moment and try once more. The common failure is a file still
     * held open by the program that just wrote it, which resolves itself.
     */
    private void copyWithRetry(Path src, Path dest) throws IOException, InterruptedException {
        try {
            Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        } catch (IOException first) {
            Thread.sleep(RETRY_DELAY_MS);
            Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
        }
    }

    /** Size or modification time decides. Attributes are copied, so an unchanged file matches. */
    private boolean needsCopy(Path src, Path dest) throws IOException {
        if (!Files.exists(dest)) {
            return true;
        }
        if (Files.size(src) != Files.size(dest)) {
            return true;
        }
        long srcTime = Files.getLastModifiedTime(src).toMillis();
        long destTime = Files.getLastModifiedTime(dest).toMillis();
        return srcTime - destTime > TIMESTAMP_TOLERANCE_MS;
    }

    // =========================================================================
    // Deleting
    // =========================================================================

    /** Mirror one source deletion, if this job is allowed to delete at all. */
    private void handleDelete(Path src) {
        if (!deletionsAllowed || !cfg.isDeleteExtraneous()) {
            return;
        }
        Path dest = destinationFor(src);
        if (dest == null || !Files.exists(dest)) {
            return;
        }
        try {
            if (Files.isDirectory(dest)) {
                deleteTree(dest);
            } else {
                Files.delete(dest);
                deletedCount++;
                log.trace("DirSync '{}' deleted {}", cfg.getName(), dest);
            }
            notifyChanged();
        } catch (IOException e) {
            errorCount++;
            log.warn("DirSync '{}' failed to delete {}: {}", cfg.getName(), dest, e.getMessage());
        }
    }

    /** Remove destination files that no longer exist in the source. */
    private void pruneDestination() throws IOException {
        List<Path> doomed = new ArrayList<>();
        Files.walkFileTree(toRoot, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (stopRequested) {
                    return FileVisitResult.TERMINATE;
                }
                Path relative = toRoot.relativize(file);
                Path source = fromRoot.resolve(relative);
                if (!isExcluded(source) && !Files.exists(source)) {
                    doomed.add(file);
                }
                return FileVisitResult.CONTINUE;
            }
        });

        for (Path file : doomed) {
            try {
                Files.delete(file);
                deletedCount++;
                log.trace("DirSync '{}' pruned {}", cfg.getName(), file);
            } catch (IOException e) {
                errorCount++;
                log.warn("DirSync '{}' failed to prune {}: {}", cfg.getName(), file, e.getMessage());
            }
        }
    }

    private void deleteTree(Path root) throws IOException {
        List<Path> entries = new ArrayList<>();
        try (var stream = Files.walk(root)) {
            stream.sorted(Comparator.reverseOrder()).forEach(entries::add);
        }
        for (Path entry : entries) {
            Files.deleteIfExists(entry);
            deletedCount++;
        }
        log.debug("DirSync '{}' deleted directory {}", cfg.getName(), root);
    }

    // =========================================================================
    // Paths, watching and exclusion
    // =========================================================================

    /** The destination twin of a source path, or null if the path is not under the source root. */
    private Path destinationFor(Path src) {
        Path absolute = src.toAbsolutePath().normalize();
        if (!absolute.startsWith(fromRoot)) {
            return null;
        }
        return toRoot.resolve(fromRoot.relativize(absolute));
    }

    /**
     * Register every directory in the tree. Watching is per-directory on Windows, so a recursive
     * watch means walking and registering each one, and doing it again for directories created
     * later.
     */
    private void registerTree(Path root) {
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                    if (!dir.equals(fromRoot) && isExcluded(dir)) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    WatchKey key = dir.register(watcher,
                            StandardWatchEventKinds.ENTRY_CREATE,
                            StandardWatchEventKinds.ENTRY_DELETE,
                            StandardWatchEventKinds.ENTRY_MODIFY);
                    watchedDirs.put(key, dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (ClosedWatchServiceException e) {
            // stopping
        } catch (IOException e) {
            log.warn("DirSync '{}' could not watch {}: {}", cfg.getName(), root, e.getMessage());
            errorCount++;
        }
    }

    /**
     * Patterns are matched against the path relative to the source root and against each of its
     * segments, so a bare name such as {@code .git} excludes that directory wherever it appears.
     */
    private boolean isExcluded(Path path) {
        if (excludeMatchers.isEmpty() || fromRoot == null) {
            return false;
        }
        Path relative;
        try {
            Path absolute = path.toAbsolutePath().normalize();
            if (!absolute.startsWith(fromRoot)) {
                return false;
            }
            relative = fromRoot.relativize(absolute);
        } catch (Exception e) {
            return false;
        }

        for (PathMatcher matcher : excludeMatchers) {
            if (matcher.matches(relative)) {
                return true;
            }
            for (Path segment : relative) {
                if (matcher.matches(segment)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Split the semicolon or comma separated pattern list into glob matchers. */
    static List<PathMatcher> compileExcludes(String patterns) {
        List<PathMatcher> matchers = new ArrayList<>();
        if (patterns == null) {
            return matchers;
        }
        for (String raw : patterns.split("[;,]")) {
            String pattern = raw.trim();
            if (pattern.isEmpty()) {
                continue;
            }
            try {
                matchers.add(FileSystems.getDefault().getPathMatcher("glob:" + pattern));
            } catch (Exception e) {
                log.warn("Ignoring unusable exclude pattern '{}': {}", pattern, e.getMessage());
            }
        }
        return matchers;
    }

    private void closeWatcher() {
        if (watcher != null) {
            try {
                watcher.close();
            } catch (IOException e) {
                log.debug("Closing watch service for '{}': {}", cfg.getName(), e.getMessage());
            }
            watcher = null;
        }
    }

    private void setStatus(String status) {
        this.status = status;
        notifyChanged();
    }

    /** Tell whoever is watching. The frame is responsible for getting onto the UI thread. */
    private void notifyChanged() {
        if (onChanged != null) {
            onChanged.run();
        }
    }
}
