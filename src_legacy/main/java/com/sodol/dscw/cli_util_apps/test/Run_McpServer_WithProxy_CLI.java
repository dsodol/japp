package com.sodol.dscw.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.dscw.mcp.generic.McpServerBackend;
import com.sodol.dscw.mcp.generic.McpServerStandalone;
import com.sodol.dscw.mcp.generic.McpBackendSettings;
import com.sodol.dscw.mcp.tools.EchoTool;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * CLI utility to run McpServerGeneric in BACKEND mode with proxy registration.
 *
 * Uses ServerRole.BACKEND — registers with proxy on startup, auth disabled.
 *
 * Server port: 8081 (backend, not tunneled)
 * Proxy URL: http://localhost:8080
 * Registration name: sputnik
 * Registration secret: test-secret
 */
public class Run_McpServer_WithProxy_CLI {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void main(String[] args) {
        Path wd = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");
        AppLogger.initializeWithConsole(wd, Run_McpServer_WithProxy_CLI.class, Level.TRACE);

        try {
            // Create settings for BACKEND mode
            McpBackendSettings settings = new McpBackendSettings() {
                @Override
                public int getMcpPort() { return 8081; }

                @Override
                public String getProxyUrl() { return "http://localhost:8080"; }

                @Override
                public String getBackendName() { return "cli"; }

                @Override
                public String getProxySecret() { return "test-secret"; }
            };

            // Create server
            McpServerBackend server = new McpServerBackend(settings, "MCP-Backend-CLI", "1.0.0");

            // Explicitly create default context and register tools (before start, so they're included in registration)
            server.getOrCreateContext("").addTool(() -> new EchoTool(), McpServerStandalone.createEchoSchema());

            // Start server (will register with proxy automatically in BACKEND mode)
            log.info("Starting MCP Server in BACKEND mode...");
            server.start();
            log.info("Server running. Press Ctrl+C to stop.");

            // Keep running until interrupted
            Thread.currentThread().join();

        } catch (Exception e) {
            log.error("Failed to start MCP server: {}", e.getMessage(), e);
            System.exit(1);
        }
    }
}
