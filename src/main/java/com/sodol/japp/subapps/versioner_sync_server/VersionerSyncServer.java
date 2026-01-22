package com.sodol.japp.subapps.versioner_sync_server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.versioner.shared.ChangeType;
import com.sodol.japp.versioner.shared.FileEntry;
import com.sodol.japp.versioner.shared.FileRoot;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;
import java.util.Base64;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * PostgreSQL connection manager and HTTP API server for Versioner.
 * Exposes REST endpoints for file root management and long-poll change notifications.
 */
public class VersionerSyncServer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final int HTTP_PORT = 8090;
    private static final long POLL_TIMEOUT_MS = 30_000;
    private static final ObjectMapper mapper = new ObjectMapper();

    private Connection connection;
    private String lastError;
    private HttpServer httpServer;

    // Long-poll support
    private final AtomicLong changeVersion = new AtomicLong(0);
    private final List<PendingPoll> waitingPolls = new CopyOnWriteArrayList<>();
    private ScheduledExecutorService pollTimeoutExecutor;

    private record PendingPoll(HttpExchange exchange, long sinceVersion,
                               Set<ChangeType> types, ScheduledFuture<?> timeout) {}

    // =========================================================================
    // Database Connection
    // =========================================================================

    public void connect(String host, int port, String database, String username, String password) {
        if (isConnected()) {
            log.debug("Already connected, disconnecting first");
            disconnect();
        }

        String url = "jdbc:postgresql://" + host + ":" + port + "/" + database;
        log.info("Connecting to PostgreSQL: {}", url);

        try {
            connection = DriverManager.getConnection(url, username, password);
            ensureSchemaExists();
            startHttpServer();
            lastError = null;
            log.info("Connected to PostgreSQL successfully");
        } catch (SQLException e) {
            lastError = e.getMessage();
            log.error("Failed to connect to PostgreSQL: {}", lastError);
            connection = null;
        } catch (IOException e) {
            lastError = "HTTP server failed: " + e.getMessage();
            log.error("Failed to start HTTP server: {}", e.getMessage());
            disconnect();
        }
    }

    private void ensureSchemaExists() throws SQLException {
        String createFileRoots = """
            CREATE TABLE IF NOT EXISTS file_roots (
                id SERIAL PRIMARY KEY,
                name VARCHAR(50) NOT NULL,
                description TEXT,
                ignore TEXT,
                created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
            """;

        String createFileRootsIndex = """
            CREATE INDEX IF NOT EXISTS idx_file_roots_name ON file_roots(name)
            """;

        String createFileEntries = """
            CREATE TABLE IF NOT EXISTS file_entries (
                id BIGSERIAL PRIMARY KEY,
                file_root_id INT NOT NULL REFERENCES file_roots(id),
                relative_path VARCHAR(500) NOT NULL,
                content BYTEA NOT NULL,
                content_hash CHAR(64) NOT NULL,
                size_bytes BIGINT NOT NULL,
                file_created_at TIMESTAMP,
                file_modified_at TIMESTAMP,
                client_ip INET,
                machine_name VARCHAR(255),
                client_read_at TIMESTAMP,
                server_received_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
            """;

        String createFileEntriesIndex = """
            CREATE INDEX IF NOT EXISTS idx_file_entries_root_path
            ON file_entries(file_root_id, relative_path)
            """;

        try (Statement stmt = connection.createStatement()) {
            stmt.execute(createFileRoots);
            stmt.execute(createFileRootsIndex);
            stmt.execute(createFileEntries);
            stmt.execute(createFileEntriesIndex);
            log.debug("Schema verified/created");
        }
    }

    public void disconnect() {
        // Stop timeout executor and complete waiting polls
        if (pollTimeoutExecutor != null) {
            pollTimeoutExecutor.shutdownNow();
            pollTimeoutExecutor = null;
        }
        for (PendingPoll poll : waitingPolls) {
            poll.timeout.cancel(false);
        }
        waitingPolls.clear();

        stopHttpServer();

        if (connection != null) {
            try {
                connection.close();
                log.info("Disconnected from PostgreSQL");
            } catch (SQLException e) {
                log.error("Error closing connection: {}", e.getMessage());
            } finally {
                connection = null;
            }
        }
    }

    public boolean isConnected() {
        if (connection == null) {
            return false;
        }
        try {
            return !connection.isClosed() && connection.isValid(1);
        } catch (SQLException e) {
            log.debug("Connection validation failed: {}", e.getMessage());
            return false;
        }
    }

    public String getLastError() {
        return lastError;
    }

    public Connection getConnection() {
        return connection;
    }

    // =========================================================================
    // HTTP Server
    // =========================================================================

    private void startHttpServer() throws IOException {
        pollTimeoutExecutor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "PollTimeout");
            t.setDaemon(true);
            return t;
        });

        httpServer = HttpServer.create(new InetSocketAddress(HTTP_PORT), 0);
        httpServer.createContext("/api/roots", this::handleRootsEndpoint);
        httpServer.createContext("/api/entries", this::handleEntriesEndpoint);
        httpServer.createContext("/api/changes", this::handleChangesEndpoint);
        httpServer.setExecutor(null);
        httpServer.start();
        log.info("HTTP server started on port {}", HTTP_PORT);
    }

    private void stopHttpServer() {
        if (httpServer != null) {
            httpServer.stop(0);
            httpServer = null;
            log.info("HTTP server stopped");
        }
    }

    // =========================================================================
    // /api/roots endpoint
    // =========================================================================

    private void handleRootsEndpoint(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        log.trace("HTTP {} {}", method, path);

        try {
            switch (method) {
                case "GET" -> handleGetRoots(exchange);
                case "POST" -> handleCreateRoot(exchange);
                case "PUT" -> handleUpdateRoot(exchange);
                default -> sendError(exchange, 405, "Method not allowed");
            }
        } catch (SQLException e) {
            log.error("Database error: {}", e.getMessage());
            sendError(exchange, 500, "Database error: " + e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error: {}", e.getMessage(), e);
            sendError(exchange, 500, "Internal error: " + e.getMessage());
        }
    }

    private void handleGetRoots(HttpExchange exchange) throws IOException, SQLException {
        List<FileRoot> roots = getAllRoots();

        ArrayNode array = mapper.createArrayNode();
        for (FileRoot root : roots) {
            array.add(root.saveToNode());
        }

        String json = mapper.writeValueAsString(array);
        sendResponse(exchange, 200, json);
    }

    private void handleCreateRoot(HttpExchange exchange) throws IOException, SQLException {
        String body = readRequestBody(exchange);
        JsonNode node = mapper.readTree(body);

        FileRoot root = new FileRoot();
        root.loadFromNode(node, null);

        FileRoot created = createRoot(root);
        notifyChange(ChangeType.ROOTS);

        String json = mapper.writeValueAsString(created.saveToNode());
        sendResponse(exchange, 201, json);
    }

    private void handleUpdateRoot(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getPath();
        String[] parts = path.split("/");
        if (parts.length < 4) {
            sendError(exchange, 400, "Missing root ID in path");
            return;
        }

        int id;
        try {
            id = Integer.parseInt(parts[3]);
        } catch (NumberFormatException e) {
            sendError(exchange, 400, "Invalid root ID");
            return;
        }

        String body = readRequestBody(exchange);
        JsonNode node = mapper.readTree(body);

        FileRoot root = new FileRoot();
        root.loadFromNode(node, null);
        root.setId(id);

        FileRoot updated = updateRoot(root);
        if (updated == null) {
            sendError(exchange, 404, "Root not found");
            return;
        }

        notifyChange(ChangeType.ROOTS);

        String json = mapper.writeValueAsString(updated.saveToNode());
        sendResponse(exchange, 200, json);
    }

    // =========================================================================
    // /api/entries endpoint
    // =========================================================================

    private void handleEntriesEndpoint(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        log.trace("HTTP {} {}", method, path);

        try {
            switch (method) {
                case "POST" -> handleCreateEntry(exchange);
                default -> sendError(exchange, 405, "Method not allowed");
            }
        } catch (SQLException e) {
            log.error("Database error: {}", e.getMessage());
            sendError(exchange, 500, "Database error: " + e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error: {}", e.getMessage(), e);
            sendError(exchange, 500, "Internal error: " + e.getMessage());
        }
    }

    private void handleCreateEntry(HttpExchange exchange) throws IOException, SQLException {
        String body = readRequestBody(exchange);
        JsonNode node = mapper.readTree(body);

        FileEntry entry = new FileEntry();
        entry.loadFromNode(node, null);

        // Get client IP from the request
        String clientIp = exchange.getRemoteAddress().getAddress().getHostAddress();
        entry.setClientIp(clientIp);

        FileEntry created = createFileEntry(entry);

        String json = mapper.writeValueAsString(created.saveToNode());
        sendResponse(exchange, 201, json);
        log.info("Created file entry: {} (root={}, size={})",
                entry.getRelativePath(), entry.getFileRootId(), entry.getSizeBytes());
    }

    // =========================================================================
    // /api/changes endpoint (long-poll)
    // =========================================================================

    private void handleChangesEndpoint(HttpExchange exchange) {
        String query = exchange.getRequestURI().getQuery();
        log.trace("HTTP GET /api/changes?{}", query);

        long since = parseQueryParamLong(query, "since", 0);
        Set<ChangeType> types = parseChangeTypes(query);

        long currentVersion = changeVersion.get();

        if (currentVersion > since) {
            // Already changed, return immediately
            sendChangesResponse(exchange, currentVersion, types);
        } else {
            // Queue for long-poll with timeout
            ScheduledFuture<?> timeout = pollTimeoutExecutor.schedule(() -> {
                completePollWithTimeout(exchange, since);
            }, POLL_TIMEOUT_MS, TimeUnit.MILLISECONDS);

            PendingPoll poll = new PendingPoll(exchange, since, types, timeout);
            waitingPolls.add(poll);
            log.trace("Queued long-poll, {} waiting", waitingPolls.size());
        }
    }

    private void completePollWithTimeout(HttpExchange exchange, long sinceVersion) {
        // Find and remove this poll
        Iterator<PendingPoll> it = waitingPolls.iterator();
        while (it.hasNext()) {
            PendingPoll poll = it.next();
            if (poll.exchange == exchange) {
                it.remove();
                // Return current version with no changes (timeout)
                sendChangesResponse(exchange, changeVersion.get(), Set.of());
                log.trace("Long-poll timeout, {} remaining", waitingPolls.size());
                return;
            }
        }
    }

    private void notifyChange(ChangeType type) {
        changeVersion.incrementAndGet();
        log.debug("Change notification: {} (version={})", type, changeVersion.get());
        wakeWaitingPolls(type);
    }

    private void wakeWaitingPolls(ChangeType changedType) {
        // CopyOnWriteArrayList doesn't support iterator.remove(), so collect and remove
        List<PendingPoll> toWake = new ArrayList<>();
        for (PendingPoll poll : waitingPolls) {
            if (poll.types.isEmpty() || poll.types.contains(changedType)) {
                toWake.add(poll);
            }
        }
        for (PendingPoll poll : toWake) {
            waitingPolls.remove(poll);
            poll.timeout.cancel(false);
            sendChangesResponse(poll.exchange, changeVersion.get(), Set.of(changedType));
        }
        log.trace("Woke {} polls for {}, {} remaining", toWake.size(), changedType, waitingPolls.size());
    }

    private void sendChangesResponse(HttpExchange exchange, long version, Set<ChangeType> changed) {
        try {
            ObjectNode response = mapper.createObjectNode();
            response.put("version", version);
            ArrayNode arr = response.putArray("changed");
            for (ChangeType t : changed) {
                arr.add(t.value());
            }
            sendResponse(exchange, 200, response.toString());
        } catch (IOException e) {
            log.debug("Failed to send changes response (client disconnected?): {}", e.getMessage());
        }
    }

    private long parseQueryParamLong(String query, String name, long defaultValue) {
        if (query == null) return defaultValue;
        for (String param : query.split("&")) {
            String[] kv = param.split("=", 2);
            if (kv.length == 2 && kv[0].equals(name)) {
                try {
                    return Long.parseLong(kv[1]);
                } catch (NumberFormatException e) {
                    return defaultValue;
                }
            }
        }
        return defaultValue;
    }

    private Set<ChangeType> parseChangeTypes(String query) {
        if (query == null) return Set.of();
        for (String param : query.split("&")) {
            String[] kv = param.split("=", 2);
            if (kv.length == 2 && kv[0].equals("types") && !kv[1].isEmpty()) {
                Set<ChangeType> types = new HashSet<>();
                for (String value : kv[1].split(",")) {
                    try {
                        types.add(ChangeType.fromValue(value.trim()));
                    } catch (IllegalArgumentException e) {
                        log.debug("Unknown change type: {}", value);
                    }
                }
                return types;
            }
        }
        return Set.of();
    }

    // =========================================================================
    // HTTP Helpers
    // =========================================================================

    private String readRequestBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void sendResponse(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private void sendError(HttpExchange exchange, int status, String message) throws IOException {
        String json = "{\"error\":\"" + message.replace("\"", "\\\"") + "\"}";
        sendResponse(exchange, status, json);
    }

    // =========================================================================
    // Database Operations
    // =========================================================================

    public List<FileRoot> getAllRoots() throws SQLException {
        List<FileRoot> roots = new ArrayList<>();
        String sql = "SELECT id, name, description, ignore, created_at FROM file_roots ORDER BY id";

        try (Statement stmt = connection.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                roots.add(rowToFileRoot(rs));
            }
        }

        log.debug("Loaded {} roots from database", roots.size());
        return roots;
    }

    public FileRoot createRoot(FileRoot root) throws SQLException {
        String sql = "INSERT INTO file_roots (name, description, ignore) VALUES (?, ?, ?) RETURNING id, created_at";

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, root.getName());
            ps.setString(2, root.getDescription());
            ps.setString(3, root.getIgnore());

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    root.setId(rs.getInt("id"));
                    root.setCreatedAt(rs.getTimestamp("created_at").toString());
                }
            }
        }

        log.info("Created root: {}", root);
        return root;
    }

    public FileRoot updateRoot(FileRoot root) throws SQLException {
        String sql = "UPDATE file_roots SET name = ?, description = ?, ignore = ? WHERE id = ?";

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, root.getName());
            ps.setString(2, root.getDescription());
            ps.setString(3, root.getIgnore());
            ps.setInt(4, root.getId());

            int affected = ps.executeUpdate();
            if (affected == 0) {
                return null;
            }
        }

        return getRootById(root.getId());
    }

    public FileRoot getRootById(int id) throws SQLException {
        String sql = "SELECT id, name, description, ignore, created_at FROM file_roots WHERE id = ?";

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rowToFileRoot(rs);
                }
            }
        }

        return null;
    }

    private FileRoot rowToFileRoot(ResultSet rs) throws SQLException {
        FileRoot root = new FileRoot();
        root.setId(rs.getInt("id"));
        root.setName(rs.getString("name"));
        root.setDescription(rs.getString("description"));
        root.setIgnore(rs.getString("ignore"));
        Timestamp ts = rs.getTimestamp("created_at");
        root.setCreatedAt(ts != null ? ts.toString() : null);
        return root;
    }

    // =========================================================================
    // File Entry Operations
    // =========================================================================

    public FileEntry createFileEntry(FileEntry entry) throws SQLException {
        String sql = """
            INSERT INTO file_entries (
                file_root_id, relative_path, content, content_hash, size_bytes,
                file_created_at, file_modified_at, client_ip, machine_name, client_read_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?::inet, ?, ?)
            RETURNING id, server_received_at
            """;

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, entry.getFileRootId());
            ps.setString(2, entry.getRelativePath());

            // Decode Base64 content to bytes
            byte[] contentBytes = Base64.getDecoder().decode(entry.getContent());
            ps.setBytes(3, contentBytes);

            ps.setString(4, entry.getContentHash());
            ps.setLong(5, entry.getSizeBytes());

            // Timestamps - parse or set null
            ps.setTimestamp(6, parseTimestamp(entry.getFileCreatedAt()));
            ps.setTimestamp(7, parseTimestamp(entry.getFileModifiedAt()));
            ps.setString(8, entry.getClientIp());
            ps.setString(9, entry.getMachineName());
            ps.setTimestamp(10, parseTimestamp(entry.getClientReadAt()));

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    entry.setId(rs.getLong("id"));
                    Timestamp serverTs = rs.getTimestamp("server_received_at");
                    entry.setServerReceivedAt(serverTs != null ? serverTs.toString() : null);
                }
            }
        }

        return entry;
    }

    private Timestamp parseTimestamp(String ts) {
        if (ts == null || ts.isEmpty()) {
            return null;
        }
        try {
            return Timestamp.valueOf(ts);
        } catch (IllegalArgumentException e) {
            log.debug("Failed to parse timestamp: {}", ts);
            return null;
        }
    }
}
