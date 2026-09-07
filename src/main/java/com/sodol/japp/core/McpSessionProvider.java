package com.sodol.japp.core;

import java.util.List;

/** Open MCP sessions available for editor collaboration. Called on the SWT thread. */
public interface McpSessionProvider {
    /** The id includes the provider name and must match the identity bound to its MCP tools. */
    record Session(String id, String label) {}

    List<Session> listMcpSessions();
}
