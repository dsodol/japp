package com.sodol.japp.subapps.versioner_sync_server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.versioner.shared.ChangeType;
import com.sodol.japp.versioner.shared.DirEntry;
import com.sodol.japp.versioner.shared.FileEntry;
import com.sodol.japp.versioner.shared.FileInfo;
import com.sodol.japp.versioner.shared.FileRoot;
import com.sodol.japp.versioner.shared.FileUploadResult;
import com.sodol.japp.versioner.shared.FileVersion;
import com.sodol.japp.versioner.shared.TreeResponse;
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

        // New schema: dirs, files, versions tables
        String createDirs = """
            CREATE TABLE IF NOT EXISTS dirs (
                dir_id SERIAL PRIMARY KEY,
                root_id INT NOT NULL,
                parent_id INT,
                name VARCHAR(255) NOT NULL,
                is_deleted BOOLEAN DEFAULT FALSE,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """;

        String createDirsIndexRoot = """
            CREATE INDEX IF NOT EXISTS idx_dirs_root ON dirs(root_id)
            """;

        String createDirsIndexParent = """
            CREATE INDEX IF NOT EXISTS idx_dirs_parent ON dirs(parent_id)
            """;

        String createFiles = """
            CREATE TABLE IF NOT EXISTS files (
                file_id SERIAL PRIMARY KEY,
                dir_id INT NOT NULL,
                name VARCHAR(255) NOT NULL,
                last_version_id BIGINT,
                is_deleted BOOLEAN DEFAULT FALSE,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """;

        String createFilesIndex = """
            CREATE INDEX IF NOT EXISTS idx_files_dir ON files(dir_id)
            """;

        String createVersions = """
            CREATE TABLE IF NOT EXISTS versions (
                version_id BIGSERIAL PRIMARY KEY,
                file_id INT NOT NULL,
                prev_version_id BIGINT,
                content BYTEA NOT NULL,
                content_hash CHAR(64) NOT NULL,
                size_bytes BIGINT NOT NULL,
                file_modified_at TIMESTAMP,
                client_ip INET,
                machine_name VARCHAR(255),
                server_received_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """;

        String createVersionsIndex = """
            CREATE INDEX IF NOT EXISTS idx_versions_file ON versions(file_id)
            """;

        try (Statement stmt = connection.createStatement()) {
            stmt.execute(createFileRoots);
            stmt.execute(createFileRootsIndex);
            stmt.execute(createFileEntries);
            stmt.execute(createFileEntriesIndex);

            // New tables
            stmt.execute(createDirs);
            stmt.execute(createDirsIndexRoot);
            stmt.execute(createDirsIndexParent);
            stmt.execute(createFiles);
            stmt.execute(createFilesIndex);
            stmt.execute(createVersions);
            stmt.execute(createVersionsIndex);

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
        httpServer.createContext("/api/dirs", this::handleDirsEndpoint);
        httpServer.createContext("/api/files", this::handleFilesEndpoint);
        httpServer.createContext("/api/versions", this::handleVersionsEndpoint);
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
            // Check for /api/roots/{id}/tree pattern
            if (method.equals("GET") && path.matches("/api/roots/\\d+/tree")) {
                handleGetTree(exchange);
                return;
            }

            switch (method) {
                case "GET" -> handleGetRoots(exchange);
                case "POST" -> handleCreateRoot(exchange);
                case "PUT" -> handleUpdateRoot(exchange);
                case "DELETE" -> handleDeleteRoot(exchange);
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

    private void handleGetTree(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getPath();
        String[] parts = path.split("/");
        int rootId = Integer.parseInt(parts[3]);

        String query = exchange.getRequestURI().getQuery();
        boolean includeDeleted = parseQueryParamBoolean(query, "includeDeleted", false);

        TreeResponse tree = getTree(rootId, includeDeleted);
        String json = mapper.writeValueAsString(tree.saveToNode());
        sendResponse(exchange, 200, json);
    }

    private void handleDeleteRoot(HttpExchange exchange) throws IOException, SQLException {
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

        softDeleteRoot(id);
        notifyChange(ChangeType.ROOTS);
        sendResponse(exchange, 204, "");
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

    private boolean parseQueryParamBoolean(String query, String name, boolean defaultValue) {
        if (query == null) return defaultValue;
        for (String param : query.split("&")) {
            String[] kv = param.split("=", 2);
            if (kv.length == 2 && kv[0].equals(name)) {
                return "true".equalsIgnoreCase(kv[1]);
            }
        }
        return defaultValue;
    }

    // =========================================================================
    // /api/dirs endpoint
    // =========================================================================

    private void handleDirsEndpoint(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        log.trace("HTTP {} {}", method, path);

        try {
            // Check for /api/dirs/{id}/files pattern (file upload)
            if (method.equals("POST") && path.matches("/api/dirs/\\d+/files")) {
                handleUploadFile(exchange);
                return;
            }

            switch (method) {
                case "POST" -> handleCreateDir(exchange);
                case "PUT" -> handleRenameDir(exchange);
                case "DELETE" -> handleDeleteDir(exchange);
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

    private void handleCreateDir(HttpExchange exchange) throws IOException, SQLException {
        String body = readRequestBody(exchange);
        JsonNode node = mapper.readTree(body);

        int rootId = node.get("rootId").asInt();
        Integer parentId = node.has("parentId") && !node.get("parentId").isNull()
                ? node.get("parentId").asInt() : null;
        String name = node.get("name").asText();

        DirEntry created = createDir(rootId, parentId, name);

        String json = mapper.writeValueAsString(created.saveToNode());
        sendResponse(exchange, 201, json);
    }

    private void handleRenameDir(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getPath();
        String[] parts = path.split("/");
        if (parts.length < 4) {
            sendError(exchange, 400, "Missing dir ID in path");
            return;
        }

        int dirId;
        try {
            dirId = Integer.parseInt(parts[3]);
        } catch (NumberFormatException e) {
            sendError(exchange, 400, "Invalid dir ID");
            return;
        }

        String body = readRequestBody(exchange);
        JsonNode node = mapper.readTree(body);
        String newName = node.get("name").asText();

        DirEntry renamed = renameDir(dirId, newName);
        if (renamed == null) {
            sendError(exchange, 404, "Directory not found");
            return;
        }

        String json = mapper.writeValueAsString(renamed.saveToNode());
        sendResponse(exchange, 200, json);
    }

    private void handleUploadFile(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getPath();
        String[] parts = path.split("/");
        int dirId = Integer.parseInt(parts[3]);

        String body = readRequestBody(exchange);
        JsonNode node = mapper.readTree(body);

        String fileName = node.get("name").asText();
        String contentBase64 = node.get("content").asText();
        byte[] content = Base64.getDecoder().decode(contentBase64);
        String contentHash = node.get("contentHash").asText();
        long sizeBytes = node.get("sizeBytes").asLong();
        String machineName = node.has("machineName") ? node.get("machineName").asText() : null;
        String fileModifiedAt = node.has("fileModifiedAt") ? node.get("fileModifiedAt").asText() : null;

        String clientIp = exchange.getRemoteAddress().getAddress().getHostAddress();

        FileUploadResult result = uploadFile(dirId, fileName, content, contentHash, sizeBytes,
                clientIp, machineName, fileModifiedAt);

        String json = mapper.writeValueAsString(result.saveToNode());
        sendResponse(exchange, 201, json);
    }

    private void handleDeleteDir(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getPath();
        String[] parts = path.split("/");
        if (parts.length < 4) {
            sendError(exchange, 400, "Missing dir ID in path");
            return;
        }

        int dirId;
        try {
            dirId = Integer.parseInt(parts[3]);
        } catch (NumberFormatException e) {
            sendError(exchange, 400, "Invalid dir ID");
            return;
        }

        softDeleteDir(dirId);
        sendResponse(exchange, 204, "");
    }

    // =========================================================================
    // /api/files endpoint
    // =========================================================================

    private void handleFilesEndpoint(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        log.trace("HTTP {} {}", method, path);

        try {
            // Check for /api/files/{id}/versions pattern
            if (method.equals("GET") && path.matches("/api/files/\\d+/versions")) {
                handleGetVersions(exchange);
                return;
            }

            switch (method) {
                case "DELETE" -> handleDeleteFile(exchange);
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

    private void handleGetVersions(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getPath();
        String[] parts = path.split("/");
        int fileId = Integer.parseInt(parts[3]);

        List<FileVersion> versions = getVersions(fileId);

        ArrayNode array = mapper.createArrayNode();
        for (FileVersion v : versions) {
            array.add(v.saveToNode());
        }

        String json = mapper.writeValueAsString(array);
        sendResponse(exchange, 200, json);
    }

    private void handleDeleteFile(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getPath();
        String[] parts = path.split("/");
        if (parts.length < 4) {
            sendError(exchange, 400, "Missing file ID in path");
            return;
        }

        int fileId;
        try {
            fileId = Integer.parseInt(parts[3]);
        } catch (NumberFormatException e) {
            sendError(exchange, 400, "Invalid file ID");
            return;
        }

        softDeleteFile(fileId);
        sendResponse(exchange, 204, "");
    }

    // =========================================================================
    // /api/versions endpoint
    // =========================================================================

    private void handleVersionsEndpoint(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String path = exchange.getRequestURI().getPath();
        log.trace("HTTP {} {}", method, path);

        try {
            // Check for /api/versions/{id}/content pattern
            if (method.equals("GET") && path.matches("/api/versions/\\d+/content")) {
                handleDownloadVersion(exchange);
                return;
            }

            sendError(exchange, 405, "Method not allowed");
        } catch (SQLException e) {
            log.error("Database error: {}", e.getMessage());
            sendError(exchange, 500, "Database error: " + e.getMessage());
        } catch (Exception e) {
            log.error("Unexpected error: {}", e.getMessage(), e);
            sendError(exchange, 500, "Internal error: " + e.getMessage());
        }
    }

    private void handleDownloadVersion(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getPath();
        String[] parts = path.split("/");
        long versionId = Long.parseLong(parts[3]);

        byte[] content = getVersionContent(versionId);
        if (content == null) {
            sendError(exchange, 404, "Version not found");
            return;
        }

        exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
        exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"version_" + versionId + "\"");
        exchange.sendResponseHeaders(200, content.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(content);
        }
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

    // =========================================================================
    // Directory, File, Version Operations (new schema)
    // =========================================================================

    public TreeResponse getTree(int rootId, boolean includeDeleted) throws SQLException {
        TreeResponse tree = new TreeResponse();

        // Get all directories for this root
        String dirSql = includeDeleted
                ? "SELECT dir_id, root_id, parent_id, name, is_deleted, created_at FROM dirs WHERE root_id = ? ORDER BY dir_id"
                : "SELECT dir_id, root_id, parent_id, name, is_deleted, created_at FROM dirs WHERE root_id = ? AND is_deleted = FALSE ORDER BY dir_id";

        try (PreparedStatement ps = connection.prepareStatement(dirSql)) {
            ps.setInt(1, rootId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    tree.getDirs().add(rowToDir(rs));
                }
            }
        }

        // Get all files for directories in this root
        if (!tree.getDirs().isEmpty()) {
            StringBuilder dirIds = new StringBuilder();
            for (DirEntry dir : tree.getDirs()) {
                if (dirIds.length() > 0) dirIds.append(",");
                dirIds.append(dir.getDirId());
            }

            String fileSql = includeDeleted
                    ? "SELECT file_id, dir_id, name, last_version_id, is_deleted, created_at FROM files WHERE dir_id IN (" + dirIds + ") ORDER BY file_id"
                    : "SELECT file_id, dir_id, name, last_version_id, is_deleted, created_at FROM files WHERE dir_id IN (" + dirIds + ") AND is_deleted = FALSE ORDER BY file_id";

            try (Statement stmt = connection.createStatement();
                 ResultSet rs = stmt.executeQuery(fileSql)) {
                while (rs.next()) {
                    tree.getFiles().add(rowToFileInfo(rs));
                }
            }
        }

        log.debug("Loaded tree for root {}: {} dirs, {} files", rootId, tree.getDirs().size(), tree.getFiles().size());
        return tree;
    }

    public void softDeleteRoot(int rootId) throws SQLException {
        // Soft delete all directories in this root
        String deleteDirsSql = "UPDATE dirs SET is_deleted = TRUE WHERE root_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(deleteDirsSql)) {
            ps.setInt(1, rootId);
            ps.executeUpdate();
        }

        // Soft delete all files in directories of this root
        String deleteFilesSql = "UPDATE files SET is_deleted = TRUE WHERE dir_id IN (SELECT dir_id FROM dirs WHERE root_id = ?)";
        try (PreparedStatement ps = connection.prepareStatement(deleteFilesSql)) {
            ps.setInt(1, rootId);
            ps.executeUpdate();
        }

        log.info("Soft deleted root {} and all its contents", rootId);
    }

    public void softDeleteDir(int dirId) throws SQLException {
        // Soft delete this directory
        String deleteDirSql = "UPDATE dirs SET is_deleted = TRUE WHERE dir_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(deleteDirSql)) {
            ps.setInt(1, dirId);
            ps.executeUpdate();
        }

        // Soft delete all subdirectories (recursive via WITH RECURSIVE)
        String deleteSubdirsSql = """
            WITH RECURSIVE subdirs AS (
                SELECT dir_id FROM dirs WHERE parent_id = ?
                UNION ALL
                SELECT d.dir_id FROM dirs d JOIN subdirs s ON d.parent_id = s.dir_id
            )
            UPDATE dirs SET is_deleted = TRUE WHERE dir_id IN (SELECT dir_id FROM subdirs)
            """;
        try (PreparedStatement ps = connection.prepareStatement(deleteSubdirsSql)) {
            ps.setInt(1, dirId);
            ps.executeUpdate();
        }

        // Soft delete all files in this directory and subdirectories
        String deleteFilesSql = """
            WITH RECURSIVE subdirs AS (
                SELECT ? AS dir_id
                UNION ALL
                SELECT d.dir_id FROM dirs d JOIN subdirs s ON d.parent_id = s.dir_id
            )
            UPDATE files SET is_deleted = TRUE WHERE dir_id IN (SELECT dir_id FROM subdirs)
            """;
        try (PreparedStatement ps = connection.prepareStatement(deleteFilesSql)) {
            ps.setInt(1, dirId);
            ps.executeUpdate();
        }

        log.info("Soft deleted directory {} and all its contents", dirId);
    }

    public void softDeleteFile(int fileId) throws SQLException {
        String sql = "UPDATE files SET is_deleted = TRUE WHERE file_id = ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, fileId);
            ps.executeUpdate();
        }
        log.info("Soft deleted file {}", fileId);
    }

    public List<FileVersion> getVersions(int fileId) throws SQLException {
        List<FileVersion> versions = new ArrayList<>();

        // Get versions without content, ordered by version_id descending (newest first)
        String sql = """
            SELECT version_id, file_id, prev_version_id, content_hash, size_bytes,
                   file_modified_at, client_ip, machine_name, server_received_at
            FROM versions WHERE file_id = ? ORDER BY version_id DESC
            """;

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    versions.add(rowToVersion(rs, false));
                }
            }
        }

        log.debug("Loaded {} versions for file {}", versions.size(), fileId);
        return versions;
    }

    public byte[] getVersionContent(long versionId) throws SQLException {
        String sql = "SELECT content FROM versions WHERE version_id = ?";

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, versionId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getBytes("content");
                }
            }
        }

        return null;
    }

    private DirEntry rowToDir(ResultSet rs) throws SQLException {
        DirEntry dir = new DirEntry();
        dir.setDirId(rs.getInt("dir_id"));
        dir.setRootId(rs.getInt("root_id"));
        int parentId = rs.getInt("parent_id");
        dir.setParentId(rs.wasNull() ? null : parentId);
        dir.setName(rs.getString("name"));
        dir.setDeleted(rs.getBoolean("is_deleted"));
        Timestamp ts = rs.getTimestamp("created_at");
        dir.setCreatedAt(ts != null ? ts.toString() : null);
        return dir;
    }

    private FileInfo rowToFileInfo(ResultSet rs) throws SQLException {
        FileInfo file = new FileInfo();
        file.setFileId(rs.getInt("file_id"));
        file.setDirId(rs.getInt("dir_id"));
        file.setName(rs.getString("name"));
        long lastVersionId = rs.getLong("last_version_id");
        file.setLastVersionId(rs.wasNull() ? null : lastVersionId);
        file.setDeleted(rs.getBoolean("is_deleted"));
        Timestamp ts = rs.getTimestamp("created_at");
        file.setCreatedAt(ts != null ? ts.toString() : null);
        return file;
    }

    private FileVersion rowToVersion(ResultSet rs, boolean includeContent) throws SQLException {
        FileVersion version = new FileVersion();
        version.setVersionId(rs.getLong("version_id"));
        version.setFileId(rs.getInt("file_id"));
        long prevVersionId = rs.getLong("prev_version_id");
        version.setPrevVersionId(rs.wasNull() ? null : prevVersionId);
        version.setContentHash(rs.getString("content_hash"));
        version.setSizeBytes(rs.getLong("size_bytes"));

        Timestamp fileModified = rs.getTimestamp("file_modified_at");
        version.setFileModifiedAt(fileModified != null ? fileModified.toString() : null);

        // client_ip is stored as INET, retrieve as string
        Object clientIp = rs.getObject("client_ip");
        version.setClientIp(clientIp != null ? clientIp.toString() : null);

        version.setMachineName(rs.getString("machine_name"));

        Timestamp serverReceived = rs.getTimestamp("server_received_at");
        version.setServerReceivedAt(serverReceived != null ? serverReceived.toString() : null);

        if (includeContent) {
            byte[] content = rs.getBytes("content");
            if (content != null) {
                version.setContent(Base64.getEncoder().encodeToString(content));
            }
        }

        return version;
    }

    // =========================================================================
    // Directory and File Creation Operations
    // =========================================================================

    public DirEntry createDir(int rootId, Integer parentId, String name) throws SQLException {
        String sql = "INSERT INTO dirs (root_id, parent_id, name) VALUES (?, ?, ?) RETURNING dir_id, created_at";

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, rootId);
            if (parentId != null) {
                ps.setInt(2, parentId);
            } else {
                ps.setNull(2, Types.INTEGER);
            }
            ps.setString(3, name);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    DirEntry dir = new DirEntry(rootId, parentId, name);
                    dir.setDirId(rs.getInt("dir_id"));
                    dir.setCreatedAt(rs.getTimestamp("created_at").toString());
                    log.info("Created directory: {} in root {}", name, rootId);
                    return dir;
                }
            }
        }

        throw new SQLException("Failed to create directory");
    }

    public DirEntry renameDir(int dirId, String newName) throws SQLException {
        String sql = """
            UPDATE dirs SET name = ? WHERE dir_id = ?
            RETURNING dir_id, root_id, parent_id, name, is_deleted, created_at
            """;

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, newName);
            ps.setInt(2, dirId);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    DirEntry dir = rowToDir(rs);
                    log.info("Renamed directory {} to '{}'", dirId, newName);
                    return dir;
                }
            }
        }

        return null;
    }

    public FileUploadResult uploadFile(int dirId, String fileName, byte[] content,
            String contentHash, long sizeBytes, String clientIp, String machineName,
            String fileModifiedAt) throws SQLException {

        // Step 1: Find or create file record
        FileInfo file = findFileByName(dirId, fileName);
        Long prevVersionId = null;

        if (file == null) {
            // Create new file record
            file = createFileRecord(dirId, fileName);
        } else {
            // Use existing file, get last version for linking
            prevVersionId = file.getLastVersionId();
        }

        // Step 2: Create version record
        FileVersion version = createVersionRecord(file.getFileId(), prevVersionId, content,
                contentHash, sizeBytes, clientIp, machineName, fileModifiedAt);

        // Step 3: Update file's lastVersionId
        updateFileLastVersion(file.getFileId(), version.getVersionId());
        file.setLastVersionId(version.getVersionId());

        log.info("Uploaded file '{}' to dir {} (version {})", fileName, dirId, version.getVersionId());
        return new FileUploadResult(file, version);
    }

    private FileInfo findFileByName(int dirId, String fileName) throws SQLException {
        String sql = """
            SELECT file_id, dir_id, name, last_version_id, is_deleted, created_at
            FROM files WHERE dir_id = ? AND name = ? AND is_deleted = FALSE
            """;

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, dirId);
            ps.setString(2, fileName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rowToFileInfo(rs);
                }
            }
        }
        return null;
    }

    private FileInfo createFileRecord(int dirId, String fileName) throws SQLException {
        String sql = "INSERT INTO files (dir_id, name) VALUES (?, ?) RETURNING file_id, created_at";

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, dirId);
            ps.setString(2, fileName);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    FileInfo file = new FileInfo(dirId, fileName);
                    file.setFileId(rs.getInt("file_id"));
                    file.setCreatedAt(rs.getTimestamp("created_at").toString());
                    return file;
                }
            }
        }

        throw new SQLException("Failed to create file record");
    }

    private FileVersion createVersionRecord(int fileId, Long prevVersionId, byte[] content,
            String contentHash, long sizeBytes, String clientIp, String machineName,
            String fileModifiedAt) throws SQLException {

        String sql = """
            INSERT INTO versions (file_id, prev_version_id, content, content_hash, size_bytes,
                file_modified_at, client_ip, machine_name)
            VALUES (?, ?, ?, ?, ?, ?, ?::inet, ?)
            RETURNING version_id, server_received_at
            """;

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setInt(1, fileId);
            if (prevVersionId != null) {
                ps.setLong(2, prevVersionId);
            } else {
                ps.setNull(2, Types.BIGINT);
            }
            ps.setBytes(3, content);
            ps.setString(4, contentHash);
            ps.setLong(5, sizeBytes);
            ps.setTimestamp(6, parseTimestamp(fileModifiedAt));
            ps.setString(7, clientIp);
            ps.setString(8, machineName);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    FileVersion version = new FileVersion();
                    version.setVersionId(rs.getLong("version_id"));
                    version.setFileId(fileId);
                    version.setPrevVersionId(prevVersionId);
                    version.setContentHash(contentHash);
                    version.setSizeBytes(sizeBytes);
                    version.setMachineName(machineName);
                    version.setServerReceivedAt(rs.getTimestamp("server_received_at").toString());
                    return version;
                }
            }
        }

        throw new SQLException("Failed to create version record");
    }

    private void updateFileLastVersion(int fileId, long versionId) throws SQLException {
        String sql = "UPDATE files SET last_version_id = ? WHERE file_id = ?";

        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, versionId);
            ps.setInt(2, fileId);
            ps.executeUpdate();
        }
    }
}
