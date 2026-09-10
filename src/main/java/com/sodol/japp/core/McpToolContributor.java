package com.sodol.japp.core;

import com.sodol.dscw.mcp.generic.McpContext;
import com.sodol.infra.SandboxRegistry;

/**
 * Subapps that add tools to each chat session's MCP context. A hosting subapp (HeadlessRider,
 * Codex UI) calls this for every loaded contributor when it creates a session context, so editors
 * living in other projects can expose tools without the host referencing their classes.
 */
public interface McpToolContributor {
    /**
     * @param sessionId provider-qualified id such as {@code "headless_rider:<uuid>"}; it matches
     *                  {@link McpSessionProvider.Session#id()} for the same chat.
     */
    void registerMcpTools(McpContext context, SandboxRegistry registry, String sessionId);
}
