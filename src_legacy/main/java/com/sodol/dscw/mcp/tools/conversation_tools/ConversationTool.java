package com.sodol.dscw.mcp.tools.conversation_tools;

/**
 * Marker interface for 3waym collaboration tools.
 *
 * <p>Tools implementing this interface provide:
 * <ul>
 *   <li>Session management (start, join, leave, status)</li>
 *   <li>Messaging (send, read with polling support)</li>
 * </ul>
 *
 * <p>All conversation tools share state via {@link ConversationManager}.
 */
public interface ConversationTool {
}
