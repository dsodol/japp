package com.sodol.dscw.mcp.tools.env_tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * JVM-wide registry of processes launched by MCP tools.
 * Tools add entries; UI (McpProcessesFrame in default_subapp) lists them.
 * In-memory only: covers this JVM's launches, gone on restart.
 */
public class McpProcessRegistry {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final List<McpProcessEntry> entries = new CopyOnWriteArrayList<>();

    private McpProcessRegistry() {
    }

    public static void add(McpProcessEntry entry) {
        entries.add(entry);
        log.debug("Registered process: pid={}, name={}, console={}", entry.getPid(), entry.getName(), entry.isConsole());
    }

    /** Snapshot copy, launch order. */
    public static List<McpProcessEntry> list() {
        return new ArrayList<>(entries);
    }

    public static void removeCompleted() {
        int before = entries.size();
        entries.removeIf(e -> !e.isRunning());
        log.debug("Cleared {} completed process entries", before - entries.size());
    }
}
