package com.sodol.dscw.subapps.gitwatch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * SQLite database for GitWatch operation records.
 *
 * Provides persistent storage for commit and error records with proper
 * transaction support and schema enforcement.
 */
public class GitWatchOpsDb {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Path dbFile;
    private Connection connection;

    protected DateTimeFormatter dateTimeFormatter;

    public GitWatchOpsDb(Path dbFile, DateTimeFormatter dateTimeFormatter) {
        this.dateTimeFormatter = dateTimeFormatter;
        this.dbFile = dbFile;
        connect();
        createTables();
    }

    private void connect() {
        try {
            // Ensure parent directory exists
            Path parent = dbFile.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }

            String url = "jdbc:sqlite:" + dbFile.toAbsolutePath();
            connection = DriverManager.getConnection(url);

            // Enable foreign keys and WAL mode
            try (Statement stmt = connection.createStatement()) {
                stmt.execute("PRAGMA foreign_keys = ON");
                stmt.execute("PRAGMA journal_mode = WAL");
            }

            log.info("Connected to SQLite database: {}", dbFile.getFileName());
        } catch (Exception e) {
            log.error("Failed to connect to database: {}", e.getMessage(), e);
        }
    }

    private void createTables() {
        if (connection == null) return;

        String createOps = """
            CREATE TABLE IF NOT EXISTS ops (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp TEXT NOT NULL,
                repo_name TEXT NOT NULL,
                type TEXT NOT NULL,
                summary TEXT NOT NULL
            )
            """;

        String createOpFiles = """
            CREATE TABLE IF NOT EXISTS op_files (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                op_id INTEGER NOT NULL REFERENCES ops(id) ON DELETE CASCADE,
                file_path TEXT NOT NULL
            )
            """;

        String createOpCommands = """
            CREATE TABLE IF NOT EXISTS op_commands (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                op_id INTEGER NOT NULL REFERENCES ops(id) ON DELETE CASCADE,
                command TEXT NOT NULL,
                seq INTEGER NOT NULL
            )
            """;

        String indexTimestamp = "CREATE INDEX IF NOT EXISTS idx_ops_timestamp ON ops(timestamp)";
        String indexRepo = "CREATE INDEX IF NOT EXISTS idx_ops_repo ON ops(repo_name)";

        try (Statement stmt = connection.createStatement()) {
            stmt.execute(createOps);
            stmt.execute(createOpFiles);
            stmt.execute(createOpCommands);
            stmt.execute(indexTimestamp);
            stmt.execute(indexRepo);
            log.debug("Database tables created/verified");
        } catch (SQLException e) {
            log.error("Failed to create tables: {}", e.getMessage(), e);
        }
    }

    /**
     * Insert an operation record with all its files and commands.
     * Uses a transaction for atomicity.
     */
    public void insertOp(OpRecord op) {
        if (connection == null) {
            log.warn("insertOp: No database connection");
            return;
        }

        String insertOp = "INSERT INTO ops (timestamp, repo_name, type, summary) VALUES (?, ?, ?, ?)";
        String insertFile = "INSERT INTO op_files (op_id, file_path) VALUES (?, ?)";
        String insertCmd = "INSERT INTO op_commands (op_id, command, seq) VALUES (?, ?, ?)";

        try {
            connection.setAutoCommit(false);

            long opId;
            try (PreparedStatement ps = connection.prepareStatement(insertOp, Statement.RETURN_GENERATED_KEYS)) {
                LocalDateTime ldt = LocalDateTime.ofInstant(op.timestamp(), ZoneId.systemDefault());
                ps.setString(1, ldt.format(this.dateTimeFormatter));
                ps.setString(2, op.repoName());
                ps.setString(3, op.type().name());
                ps.setString(4, op.summary());
                ps.executeUpdate();

                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) {
                        opId = rs.getLong(1);
                    } else {
                        throw new SQLException("Failed to get generated key for op");
                    }
                }
            }

            // Insert file paths
            try (PreparedStatement ps = connection.prepareStatement(insertFile)) {
                for (String filePath : op.filePaths()) {
                    ps.setLong(1, opId);
                    ps.setString(2, filePath);
                    ps.addBatch();
                }
                ps.executeBatch();
            }

            // Insert commands with sequence
            try (PreparedStatement ps = connection.prepareStatement(insertCmd)) {
                List<String> commands = op.commandsExecuted();
                for (int i = 0; i < commands.size(); i++) {
                    ps.setLong(1, opId);
                    ps.setString(2, commands.get(i));
                    ps.setInt(3, i);
                    ps.addBatch();
                }
                ps.executeBatch();
            }

            connection.commit();
            log.trace("Inserted op: {} {} files, {} commands", op.type(), op.filePaths().size(), op.commandsExecuted().size());

        } catch (SQLException e) {
            log.error("Failed to insert op: {}", e.getMessage(), e);
            try {
                connection.rollback();
            } catch (SQLException re) {
                log.error("Rollback failed: {}", re.getMessage(), re);
            }
        } finally {
            try {
                connection.setAutoCommit(true);
            } catch (SQLException e) {
                log.error("Failed to reset auto-commit: {}", e.getMessage(), e);
            }
        }
    }

    /**
     * Load operations from the last N days.
     */
    public List<OpRecord> loadOps(int retentionDays) {
        List<OpRecord> result = new ArrayList<>();
        if (connection == null) {
            log.warn("loadOps: No database connection");
            return result;
        }

        LocalDateTime cutoff = LocalDate.now().minusDays(retentionDays).atStartOfDay();
        String cutoffStr = cutoff.format(this.dateTimeFormatter);

        String selectOps = "SELECT id, timestamp, repo_name, type, summary FROM ops WHERE timestamp >= ? ORDER BY timestamp";
        String selectFiles = "SELECT file_path FROM op_files WHERE op_id = ?";
        String selectCommands = "SELECT command FROM op_commands WHERE op_id = ? ORDER BY seq";

        try (PreparedStatement psOps = connection.prepareStatement(selectOps)) {
            psOps.setString(1, cutoffStr);

            try (ResultSet rsOps = psOps.executeQuery()) {
                while (rsOps.next()) {
                    long opId = rsOps.getLong("id");
                    LocalDateTime ldt = LocalDateTime.parse(rsOps.getString("timestamp"), this.dateTimeFormatter);
                    Instant timestamp = ldt.atZone(ZoneId.systemDefault()).toInstant();
                    String repoName = rsOps.getString("repo_name");
                    OpRecord.OpType type = OpRecord.OpType.valueOf(rsOps.getString("type"));
                    String summary = rsOps.getString("summary");

                    // Load files
                    List<String> filePaths = new ArrayList<>();
                    try (PreparedStatement psFiles = connection.prepareStatement(selectFiles)) {
                        psFiles.setLong(1, opId);
                        try (ResultSet rsFiles = psFiles.executeQuery()) {
                            while (rsFiles.next()) {
                                filePaths.add(rsFiles.getString("file_path"));
                            }
                        }
                    }

                    // Load commands
                    List<String> commands = new ArrayList<>();
                    try (PreparedStatement psCmd = connection.prepareStatement(selectCommands)) {
                        psCmd.setLong(1, opId);
                        try (ResultSet rsCmd = psCmd.executeQuery()) {
                            while (rsCmd.next()) {
                                commands.add(rsCmd.getString("command"));
                            }
                        }
                    }

                    result.add(new OpRecord(timestamp, repoName, type, summary, filePaths, commands));
                }
            }

            log.info("Loaded {} operations from database", result.size());

        } catch (SQLException e) {
            log.error("Failed to load ops: {}", e.getMessage(), e);
        }

        return result;
    }

    /**
     * Delete operations older than retention days.
     * Returns the number of deleted records.
     */
    public int deleteOldOps(int retentionDays) {
        if (connection == null) {
            log.warn("deleteOldOps: No database connection");
            return 0;
        }

        LocalDateTime cutoff = LocalDate.now().minusDays(retentionDays).atStartOfDay();
        String cutoffStr = cutoff.format(this.dateTimeFormatter);

        // With ON DELETE CASCADE, deleting from ops will also delete from op_files and op_commands
        String deleteOld = "DELETE FROM ops WHERE timestamp < ?";

        try (PreparedStatement ps = connection.prepareStatement(deleteOld)) {
            ps.setString(1, cutoffStr);
            int deleted = ps.executeUpdate();
            if (deleted > 0) {
                log.info("Deleted {} old operations from database", deleted);
            }
            return deleted;
        } catch (SQLException e) {
            log.error("Failed to delete old ops: {}", e.getMessage(), e);
            return 0;
        }
    }

    /**
     * Close the database connection.
     */
    public void close() {
        if (connection != null) {
            try {
                connection.close();
                log.debug("Database connection closed");
            } catch (SQLException e) {
                log.error("Error closing database: {}", e.getMessage(), e);
            }
        }
    }
}
