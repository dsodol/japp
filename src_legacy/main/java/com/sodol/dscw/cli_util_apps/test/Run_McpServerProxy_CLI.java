package com.sodol.dscw.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.dscw.mcp.generic.McpServerProxy;
import com.sodol.dscw.mcp.generic.McpProxySettings;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * CLI utility to run McpServer in PROXY mode.
 *
 * The proxy:
 * - Accepts backend registrations at /_register
 * - Caches tool schemas from backends
 * - Forwards tools/call requests to backends
 * - Persists registrations to data_runtime/mcp_proxy_registrations.json
 * - Health-checks backends every 30 seconds
 *
 * Server port: 8080
 * Registration secret: test-secret (backends must send as Bearer token)
 *
 * To test:
 * 1. Start this proxy (port 8080)
 * 2. Start Run_McpServerGeneric_WithProxy_CLI (port 8081, registers as "sputnik")
 * 3. Connect MCP Inspector to http://localhost:8080/sputnik/mcp
 */
public class Run_McpServerProxy_CLI {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");
    private static final int PORT = 8080;
    private static final String REGISTRATION_SECRET = "test-secret";

    public static void main(String[] args) {
        AppLogger.initializeWithConsole(WORKING_DIR, Run_McpServerProxy_CLI.class, Level.TRACE);

        try {
            // Create settings for PROXY mode
            McpProxySettings settings = new McpProxySettings() {
                @Override
                public int getMcpPort() { return PORT; }

                @Override
                public String getRegistrationSecret() { return REGISTRATION_SECRET; }

                @Override
                public boolean isAuthEnabled() { return true; }
            };

            // Create server (working directory passed to constructor)
            McpServerProxy server = new McpServerProxy(
                settings,
                "MCP-Proxy",
                "1.0.0",
                "MCP Proxy server - forwards tool calls to backends",
                WORKING_DIR
            );

            // Start server
            log.info("Starting MCP Proxy on port {}", PORT);
            log.info("Registration secret: {}", REGISTRATION_SECRET);
            log.info("Backends register at: POST http://localhost:{}/_register", PORT);
            server.start();

            log.info("Proxy running. Waiting for backend registrations...");
            log.info("Press Ctrl+C to stop.");

            // Keep running until interrupted
            Thread.currentThread().join();

        } catch (Exception e) {
            log.error("Failed to start MCP proxy: {}", e.getMessage(), e);
            System.exit(1);
        }
    }
}
