package com.sodol.dscw.subapps.gitwatch;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Record of a single GitWatch operation.
 */
public record OpRecord(
    Instant timestamp,
    String repoName,
    OpType type,
    String summary,              // e.g., "3 files committed"
    List<String> filePaths,      // Full relative paths of affected files
    List<String> commandsExecuted // Git commands that were run
) {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    public enum OpType {
        COMMIT,     // Successful commit
        ERROR       // Error occurred
    }

    /**
     * Builder for creating commit operations.
     */
    public static Builder commitBuilder(String repoName) {
        return new Builder(repoName, OpType.COMMIT);
    }

    /**
     * Create an error operation record.
     */
    public static OpRecord error(String repoName, String errorMessage, List<String> commands) {
        return new OpRecord(
            Instant.now(),
            repoName,
            OpType.ERROR,
            errorMessage,
            List.of(),
            commands != null ? commands : List.of()
        );
    }

    /**
     * Get formatted time string for display.
     */
    public String getTimeString() {
        LocalDateTime ldt = LocalDateTime.ofInstant(timestamp, ZoneId.systemDefault());
        return ldt.format(TIME_FORMAT);
    }

    /**
     * Get commit message in the format "Auto [HH:mm:ss]: N files"
     */
    public String getCommitMessage() {
        return "Auto [" + getTimeString() + "]: " + summary;
    }

    /**
     * Builder for OpRecord.
     */
    public static class Builder {
        private final String repoName;
        private final OpType type;
        private final List<String> filePaths = new ArrayList<>();
        private final List<String> commands = new ArrayList<>();

        Builder(String repoName, OpType type) {
            this.repoName = repoName;
            this.type = type;
        }

        public Builder addFile(String path) {
            filePaths.add(path);
            return this;
        }

        public Builder addFiles(List<String> paths) {
            filePaths.addAll(paths);
            return this;
        }

        public Builder addCommand(String command) {
            commands.add(command);
            return this;
        }

        public OpRecord build() {
            int count = filePaths.size();
            String summary = count + " file" + (count == 1 ? "" : "s") + " committed";
            return new OpRecord(
                Instant.now(),
                repoName,
                type,
                summary,
                List.copyOf(filePaths),
                List.copyOf(commands)
            );
        }
    }
}
