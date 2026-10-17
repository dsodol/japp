package com.sodol.japp.core;

import java.util.List;

/**
 * Open MCP sessions available for editor collaboration. Called on the SWT thread.
 *
 * <p>A provider is the subapp that owns the sessions' frames. Besides the id and the label it hands over
 * the frame itself, so that a frame elsewhere in the application can put text into the session's input
 * ({@link ContentFrame#insertSnippet}) without knowing the provider: see {@link McpSessions}.
 */
public interface McpSessionProvider {
    /**
     * The id includes the provider name and must match the identity bound to its MCP tools. The frame
     * is the session's UI, which takes text when it {@link ContentFrame#acceptsSnippets}; null when the
     * provider has none to offer.
     */
    record Session(String id, String label, ContentFrame frame) {
        public Session(String id, String label) { this(id, label, null); }
    }

    List<Session> listMcpSessions();
}
