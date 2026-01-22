package com.sodol.japp.subapps.versioner_sync_server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * PostgreSQL connection manager for Versioner sync.
 * Maintains a single connection to the database.
 */
public class VersionerSyncServer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private Connection connection;
    private String lastError;

    public void connect(String host, int port, String database, String username, String password) {
        if (isConnected()) {
            log.debug("Already connected, disconnecting first");
            disconnect();
        }

        String url = "jdbc:postgresql://" + host + ":" + port + "/" + database;
        log.info("Connecting to PostgreSQL: {}", url);

        try {
            connection = DriverManager.getConnection(url, username, password);
            lastError = null;
            log.info("Connected to PostgreSQL successfully");
        } catch (SQLException e) {
            lastError = e.getMessage();
            log.error("Failed to connect to PostgreSQL: {}", lastError);
            connection = null;
        }
    }

    public void disconnect() {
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
}
