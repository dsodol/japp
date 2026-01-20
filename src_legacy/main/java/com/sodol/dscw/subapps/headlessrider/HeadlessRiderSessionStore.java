package com.sodol.dscw.subapps.headlessrider;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.sodol.dscw.App;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Handles persistence of HeadlessRider sessions.
 *
 * Directory structure:
 *   data_runtime/headless_rider_sessions/
 *     {frameId-hash}/                       One directory per frame
 *       2026_01_03__14_30/                  Session directory (timestamp)
 *         session.json                      Session metadata
 *         0001.json                         First message (pretty-printed)
 *         0002.json                         Second message
 *         ...
 *
 * Session directories are named by start time.
 * Each message is saved as a separate numbered file for easy inspection.
 */
public class HeadlessRiderSessionStore {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final DateTimeFormatter DIR_DATE_FMT =
        DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm");
    private static final String SESSION_FILE = "session.json";

    private final ObjectMapper mapper;
    private final Path baseDir;

    protected final App app;

    public App getApp() {
        return app;
    }


    public HeadlessRiderSessionStore(App app) {
        this.app = app;
        this.mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        this.baseDir = this.getApp().getWorkingDirectory()
            .resolve("data_runtime/headless_rider_sessions");
    }

    /**
     * Get the directory for a specific frame's sessions.
     * Uses a hash of the frame ID to create a filesystem-safe name.
     */
    private Path getFrameDir(String frameId) {
        int hash = frameId.hashCode();
        String dirName = String.format("%08x", hash);
        return baseDir.resolve(dirName);
    }

    /**
     * Generate directory name for a session based on start time.
     */
    private String generateSessionDirName(HeadlessRiderSession session) {
        LocalDateTime dt = LocalDateTime.ofInstant(
            Instant.ofEpochMilli(session.getStartTime()),
            ZoneId.systemDefault()
        );
        return DIR_DATE_FMT.format(dt);
    }

    /**
     * Get the session directory path.
     */
    private Path getSessionDir(String frameId, HeadlessRiderSession session) {
        return getFrameDir(frameId).resolve(generateSessionDirName(session));
    }

    /**
     * Get the session directory path (public accessor).
     */
    public Path getSessionPath(String frameId, HeadlessRiderSession session) {
        return getSessionDir(frameId, session);
    }

    /**
     * Get the session directory path by timestamp string.
     */
    private Path getSessionDir(String frameId, String sessionTimestamp) {
        return getFrameDir(frameId).resolve(sessionTimestamp);
    }

    /**
     * Find existing session directory for a session (matches by startTime).
     * Returns null if not found.
     */
    private Path findExistingSessionDir(String frameId, HeadlessRiderSession session) {
        Path dir = getFrameDir(frameId);
        if (!Files.exists(dir)) return null;

        String dirName = generateSessionDirName(session);
        Path sessionDir = dir.resolve(dirName);
        return Files.isDirectory(sessionDir) ? sessionDir : null;
    }

    /**
     * Save session metadata to session.json.
     * Creates directories if needed.
     *
     * @throws UncheckedIOException if save fails (disk full, permissions, etc.)
     */
    public void save(String frameId, HeadlessRiderSession session) {
        Path sessionDir = getSessionDir(frameId, session);
        try {
            Files.createDirectories(sessionDir);
            Path file = sessionDir.resolve(SESSION_FILE);
            mapper.writeValue(file.toFile(), session);
            log.trace("Saved session metadata to {}", file);
        } catch (IOException e) {
            log.error("Failed to save session for frame {}: {}", frameId, e.getMessage(), e);
            throw new UncheckedIOException("Failed to save session: " + e.getMessage(), e);
        }
    }

    /**
     * Save a raw JSON message to the session directory as a numbered file.
     * Files are named 0001.json, 0002.json, etc.
     *
     * @param frameId The frame ID
     * @param session The session (used to determine directory)
     * @param rawJson The raw JSON message to save (unparsed string from Claude Code)
     * @throws UncheckedIOException if save fails
     */
    public void saveRawMessage(String frameId, HeadlessRiderSession session, String rawJson) {
        Path sessionDir = getSessionDir(frameId, session);
        try {
            Files.createDirectories(sessionDir);

            // Increment message count and save
            session.incrementMessageCount();
            String fileName = String.format("%04d.json", session.getMessageCount());
            Path file = sessionDir.resolve(fileName);

            // Pretty-print the JSON
            Object json = mapper.readValue(rawJson, Object.class);
            mapper.writeValue(file.toFile(), json);

            // Update session metadata
            save(frameId, session);
            log.trace("Saved message {} to {}", session.getMessageCount(), file);
        } catch (IOException e) {
            log.error("Failed to save message for frame {}: {}", frameId, e.getMessage(), e);
            throw new UncheckedIOException("Failed to save message: " + e.getMessage(), e);
        }
    }

    /**
     * Load all sessions for a frame, sorted by start time (oldest first).
     * Returns session metadata only; use loadMessages() to get message content.
     */
    public List<HeadlessRiderSession> loadAll(String frameId) {
        Path dir = getFrameDir(frameId);
        if (!Files.exists(dir)) {
            return new ArrayList<>();
        }

        List<HeadlessRiderSession> sessions = new ArrayList<>();
        try (Stream<Path> sessionDirs = Files.list(dir)) {
            sessionDirs.filter(Files::isDirectory)
                 .forEach(sessionDir -> {
                     Path sessionFile = sessionDir.resolve(SESSION_FILE);
                     if (Files.exists(sessionFile)) {
                         try {
                             HeadlessRiderSession session = mapper.readValue(sessionFile.toFile(), HeadlessRiderSession.class);
                             // Count message files if messageCount is 0 (migration from old format)
                             if (session.getMessageCount() == 0) {
                                 int count = countMessageFiles(sessionDir);
                                 session.setMessageCount(count);
                             }
                             sessions.add(session);
                         } catch (IOException e) {
                             log.warn("Failed to load session from {}: {}", sessionFile, e.getMessage());
                         }
                     }
                 });
        } catch (IOException e) {
            log.error("Failed to list sessions for frame {}: {}", frameId, e.getMessage(), e);
        }

        // Sort by start time, oldest first
        sessions.sort(Comparator.comparingLong(HeadlessRiderSession::getStartTime));
        return sessions;
    }

    /**
     * Count message files in a session directory.
     */
    private int countMessageFiles(Path sessionDir) {
        try (Stream<Path> files = Files.list(sessionDir)) {
            return (int) files
                .filter(p -> p.getFileName().toString().matches("\\d{4}\\.json"))
                .count();
        } catch (IOException e) {
            return 0;
        }
    }

    /**
     * Load all raw JSON messages for a session, in order.
     * Messages are reparsed on each load — we store raw JSON, not parsed objects.
     *
     * @param frameId The frame ID
     * @param session The session to load messages from
     * @return List of raw JSON strings, in order
     */
    public List<String> loadRawMessages(String frameId, HeadlessRiderSession session) {
        Path sessionDir = getSessionDir(frameId, session);
        if (!Files.exists(sessionDir)) {
            return new ArrayList<>();
        }

        List<String> messages = new ArrayList<>();
        try (Stream<Path> files = Files.list(sessionDir)) {
            List<Path> messageFiles = files
                .filter(p -> p.getFileName().toString().matches("\\d{4}\\.json"))
                .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                .toList();

            for (Path file : messageFiles) {
                try {
                    String content = Files.readString(file);
                    messages.add(content);
                } catch (IOException e) {
                    log.warn("Failed to read message file {}: {}", file, e.getMessage());
                }
            }
        } catch (IOException e) {
            log.error("Failed to list messages for session: {}", e.getMessage(), e);
        }

        return messages;
    }

    /**
     * Get the active session for a frame (the one with endTime = null).
     */
    public Optional<HeadlessRiderSession> getActiveSession(String frameId) {
        return loadAll(frameId).stream()
            .filter(HeadlessRiderSession::isActive)
            .findFirst();
    }

    /**
     * Delete all sessions for a frame.
     */
    public void deleteAll(String frameId) {
        Path dir = getFrameDir(frameId);
        if (!Files.exists(dir)) return;

        try {
            deleteDirectoryRecursively(dir);
            log.debug("Deleted session directory for frame {}", frameId);
        } catch (IOException e) {
            log.error("Failed to delete sessions for frame {}: {}", frameId, e.getMessage(), e);
        }
    }

    /**
     * Delete all previous (closed) sessions for a frame.
     * Keeps the active session if one exists.
     */
    public void deletePrevious(String frameId) {
        Path dir = getFrameDir(frameId);
        if (!Files.exists(dir)) return;

        try (Stream<Path> sessionDirs = Files.list(dir)) {
            sessionDirs.filter(Files::isDirectory)
                 .forEach(sessionDir -> {
                     Path sessionFile = sessionDir.resolve(SESSION_FILE);
                     if (Files.exists(sessionFile)) {
                         try {
                             HeadlessRiderSession session = mapper.readValue(sessionFile.toFile(), HeadlessRiderSession.class);
                             if (!session.isActive()) {
                                 deleteDirectoryRecursively(sessionDir);
                                 log.trace("Deleted previous session: {}", sessionDir);
                             }
                         } catch (IOException e) {
                             log.warn("Failed to process {}: {}", sessionDir, e.getMessage());
                         }
                     }
                 });
        } catch (IOException e) {
            log.error("Failed to clean previous sessions: {}", e.getMessage(), e);
        }
    }

    /**
     * Cleanup sessions older than specified days.
     * Called on subapp startup.
     */
    public void cleanup(int maxAgeDays) {
        if (!Files.exists(baseDir)) return;

        Instant cutoff = Instant.now().minus(maxAgeDays, ChronoUnit.DAYS);
        long cutoffMillis = cutoff.toEpochMilli();

        try (Stream<Path> frameDirs = Files.list(baseDir)) {
            frameDirs.filter(Files::isDirectory)
                     .forEach(frameDir -> cleanupFrameDir(frameDir, cutoffMillis));
        } catch (IOException e) {
            log.error("Failed to cleanup sessions: {}", e.getMessage(), e);
        }
    }

    private void cleanupFrameDir(Path frameDir, long cutoffMillis) {
        try (Stream<Path> sessionDirs = Files.list(frameDir)) {
            List<Path> toDelete = sessionDirs
                .filter(Files::isDirectory)
                .filter(sessionDir -> {
                    Path sessionFile = sessionDir.resolve(SESSION_FILE);
                    if (!Files.exists(sessionFile)) return true; // Delete orphaned dirs
                    try {
                        HeadlessRiderSession session = mapper.readValue(sessionFile.toFile(), HeadlessRiderSession.class);
                        return session.getStartTime() < cutoffMillis;
                    } catch (IOException e) {
                        return false;
                    }
                })
                .toList();

            for (Path sessionDir : toDelete) {
                try {
                    deleteDirectoryRecursively(sessionDir);
                    log.debug("Cleaned up old session: {}", sessionDir);
                } catch (IOException e) {
                    log.warn("Failed to delete old session {}: {}", sessionDir, e.getMessage());
                }
            }

            // If frame directory is now empty, delete it
            try (Stream<Path> remaining = Files.list(frameDir)) {
                if (remaining.findFirst().isEmpty()) {
                    Files.delete(frameDir);
                    log.debug("Deleted empty frame directory: {}", frameDir);
                }
            }
        } catch (IOException e) {
            log.warn("Failed to cleanup frame directory {}: {}", frameDir, e.getMessage());
        }
    }

    /**
     * Recursively delete a directory and all its contents.
     */
    private void deleteDirectoryRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) return;

        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder())
                .forEach(path -> {
                    try {
                        Files.delete(path);
                    } catch (IOException e) {
                        log.warn("Failed to delete {}: {}", path, e.getMessage());
                    }
                });
        }
    }
}
