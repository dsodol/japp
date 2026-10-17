package com.sodol.japp.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The open MCP sessions of the whole application, gathered from every {@link McpSessionProvider}, and
 * the one thing a frame wants to do with a chosen session: put text into its input. A frame that offers
 * "send this to a session" needs nothing beyond this class and {@link com.sodol.japp.ui.McpSessionCombo};
 * the providers register their sessions and frames, and no other code changes when a new one appears.
 *
 * <p>Called on the SWT thread.
 */
public final class McpSessions {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private McpSessions() { }

    /** Every provider's sessions, sorted by label then id, so a combo lists them in a stable order. */
    public static List<McpSessionProvider.Session> list(App app) {
        List<McpSessionProvider.Session> sessions = new ArrayList<>();
        for (McpSessionProvider provider : app.findSubapps(McpSessionProvider.class)) {
            sessions.addAll(provider.listMcpSessions());
        }
        sessions.sort(Comparator.comparing(McpSessionProvider.Session::label)
                .thenComparing(McpSessionProvider.Session::id));
        return sessions;
    }

    /** The session with this id, or null when no provider lists it now. */
    public static McpSessionProvider.Session find(App app, String id) {
        if (id == null || id.isEmpty()) return null;
        for (McpSessionProvider.Session session : list(app)) {
            if (session.id().equals(id)) return session;
        }
        return null;
    }

    /** True when the session is open and its frame takes text now. */
    public static boolean acceptsText(App app, String id) {
        McpSessionProvider.Session session = find(app, id);
        return session != null && session.frame() != null && !session.frame().isDisposed()
                && session.frame().acceptsSnippets();
    }

    /**
     * Put the text into the session's input at the caret. False, with a log line, when the session is
     * gone, its provider offers no frame, or the frame takes no text at the moment (a session that is
     * read-only or still starting).
     */
    public static boolean insertText(App app, String id, String text) {
        McpSessionProvider.Session session = find(app, id);
        if (session == null) {
            log.warn("No open MCP session {}", id);
            return false;
        }
        ContentFrame frame = session.frame();
        if (frame == null || frame.isDisposed()) {
            log.warn("MCP session {} ({}) offers no frame to insert text into", id, session.label());
            return false;
        }
        if (!frame.acceptsSnippets()) {
            log.warn("MCP session {} ({}) takes no text now", id, session.label());
            return false;
        }
        frame.insertSnippet(text);
        log.debug("Inserted {} characters into MCP session {} ({})", text.length(), id, session.label());
        return true;
    }
}
