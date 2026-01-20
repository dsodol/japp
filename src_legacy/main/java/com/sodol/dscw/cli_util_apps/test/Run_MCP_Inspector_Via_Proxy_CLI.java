package com.sodol.dscw.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.dscw.mcp.generic.MCP_Inspector_CLI;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * CLI utility to run MCP Inspector through Mayak proxy via Cloudflare tunnel.
 *
 * External URL: https://sodol.org (tunneled to localhost:8080)
 * Server name: sputnik
 * Full MCP endpoint: https://sodol.org/ds_proxy/sputnik/mcp
 */
public class Run_MCP_Inspector_Via_Proxy_CLI {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void main(String[] args) {
        Path wd = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");
        AppLogger.initializeWithConsole(wd, Run_MCP_Inspector_Via_Proxy_CLI.class, Level.TRACE);

        // The inspector appends /mcp to baseUrl, so don't include it here
        String baseUrl = "https://sodol.org/ds_proxy/sputnik";
        String clientId = "ds";
        String clientSecret = "sdfhgdgfhdf";

        log.info("Starting MCP Inspector via proxy...");
        log.info("  Base URL: {}", baseUrl);
        log.info("  MCP endpoint will be: {}/mcp", baseUrl);

        MCP_Inspector_CLI inspector = new MCP_Inspector_CLI(baseUrl, clientId, clientSecret);
        inspector.inspectServer();
    }
}
