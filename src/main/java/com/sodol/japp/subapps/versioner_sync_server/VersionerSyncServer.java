package com.sodol.japp.subapps.versioner_sync_server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
import java.util.ArrayList;
import java.util.List;

/**
 * PostgreSQL connection manager and HTTP API server for Versioner.
 * Exposes REST endpoints for file root management.
 */
public class VersionerSyncServer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final int HTTP_PORT = 8090;
    private static final ObjectMapper mapper = new ObjectMapper();

    private Connection connection;
    private String lastError;
    private HttpServer httpServer;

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
        String createTable = """
            CREATE TABLE IF NOT EXISTS file_roots (
                id SERIAL PRIMARY KEY,
                name VARCHAR(50) NOT NULL,
                description TEXT,
                ignore TEXT,
                created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
            )
            """;

        String createIndex = """
            CREATE INDEX IF NOT EXISTS idx_file_roots_name ON file_roots(name)
            """;

        try (Statement stmt = connection.createStatement()) {
            stmt.execute(createTable);
            stmt.execute(createIndex);
            log.debug("Schema verified/created");
        }
    }

    public void disconnect() {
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
        httpServer = HttpServer.create(new InetSocketAddress(HTTP_PORT), 0);
        httpServer.createContext("/api/roots", this::handleRootsEndpoint);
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
        String json = mapper.writeValueAsString(created.saveToNode());
        sendResponse(exchange, 201, json);
    }

    private void handleUpdateRoot(HttpExchange exchange) throws IOException, SQLException {
        String path = exchange.getRequestURI().getPath();
        // Extract ID from /api/roots/{id}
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

        String json = mapper.writeValueAsString(updated.saveToNode());
        sendResponse(exchange, 200, json);
    }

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

        // Reload to get current state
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
}
