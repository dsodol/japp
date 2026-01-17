package com.sodol.dscw.mcp.dev_mcp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Minimal stdio MCP server for testing.
 * No inheritance - standalone class using DevMcpUtils procedures.
 * Used to isolate startup time issues.
 */
public class MinimalStdioMcp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void main(String[] args) {
        System.err.println("[DIAG] MinimalStdioMcp main() entered, PID=" + ProcessHandle.current().pid());
        System.err.flush();

        var config = DevMcpUtils2.parseArgs(args);
        DevMcpUtils2.initLogging(config, MinimalStdioMcp.class);

        //var stdout = DevMcpUtils2.captureStdout();
        var lastInputTime = new java.util.concurrent.atomic.AtomicLong(System.currentTimeMillis());

        DevMcpUtils.startHeartbeat(lastInputTime);
        DevMcpUtils.runStdioLoop(System.out, lastInputTime);

        log.info("MinimalStdioMcp completed execution");
    }
}
