package com.sodol.dscw.mcp.tools.file_tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Baseline ledger for the delta tool: resolved real path -> file content as the
 * assistant last saw it. Only DeltaTool starts tracking a file; once tracked, every
 * channel where the assistant sees or determines content (complete read_file,
 * write_file, edit) refreshes the baseline so delta never reports the assistant's
 * own actions as external changes.
 *
 * In-memory, session-lifetime; lost on server restart by design (a restart also
 * invalidates the conversation's claim to have "seen" anything).
 */
public class FileSnapshotStore {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Files larger than this refuse tracking. */
    public static final int MAX_TRACKED_FILE_BYTES = 5 * 1024 * 1024;

    private final Map<String, byte[]> baselines = new ConcurrentHashMap<>();

    /** Start tracking (or advance) a baseline. Returns false when bytes exceed the cap. */
    public boolean track(String realPath, byte[] bytes) {
        if (bytes.length > MAX_TRACKED_FILE_BYTES) {
            log.debug("track refused (size {} > cap): {}", bytes.length, realPath);
            return false;
        }
        baselines.put(realPath, bytes);
        log.debug("baseline set ({} bytes): {}", bytes.length, realPath);
        return true;
    }

    /** Baseline bytes, or null when not tracked. */
    public byte[] getBaseline(String realPath) {
        return baselines.get(realPath);
    }

    public boolean isTracked(String realPath) {
        return baselines.containsKey(realPath);
    }

    /**
     * Advance the baseline of an already-tracked file; no-op for untracked paths.
     * Content grown past the cap drops tracking rather than keeping a stale baseline.
     */
    public void refreshIfTracked(String realPath, byte[] bytes) {
        if (!baselines.containsKey(realPath)) {
            return;
        }
        if (bytes.length > MAX_TRACKED_FILE_BYTES) {
            baselines.remove(realPath);
            log.debug("baseline dropped, content grew past cap: {}", realPath);
            return;
        }
        baselines.put(realPath, bytes);
        log.debug("baseline refreshed ({} bytes): {}", bytes.length, realPath);
    }

    public void drop(String realPath) {
        baselines.remove(realPath);
        log.debug("baseline dropped: {}", realPath);
    }

    public List<String> trackedPaths() {
        return new ArrayList<>(baselines.keySet());
    }
}
