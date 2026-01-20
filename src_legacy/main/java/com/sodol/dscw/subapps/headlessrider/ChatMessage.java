package com.sodol.dscw.subapps.headlessrider;

import java.time.Instant;

/**
 * Represents a single message in the conversation.
 * Immutable record for thread safety.
 *
 * Fields:
 * - role: Who sent the message (USER, ASSISTANT, SYSTEM)
 * - content: Full message content
 * - timestamp: When the message was created
 * - type: Type of message (TEXT, TOOL_USE, TOOL_RESULT, ERROR)
 * - id: Engine-assigned message ID for polling (0 if not set)
 * - file: Filename in session directory (e.g., "0003.json"), null if not persisted
 * - summary: Truncated content for polling API (null if not set)
 */
public record ChatMessage(
    Role role,
    String content,
    Instant timestamp,
    MessageType type,
    int id,
    String file,
    String summary
) {
    /**
     * Who sent the message.
     */
    public enum Role {
        USER,
        ASSISTANT,
        SYSTEM
    }

    /**
     * Type of message content.
     */
    public enum MessageType {
        TEXT,
        TOOL_USE,
        TOOL_RESULT,
        ERROR,
        RESULT
    }

    /**
     * Create a user text message.
     */
    public static ChatMessage user(String content) {
        return new ChatMessage(Role.USER, content, Instant.now(), MessageType.TEXT, 0, null, null);
    }

    /**
     * Create an assistant text message.
     */
    public static ChatMessage assistant(String content) {
        return new ChatMessage(Role.ASSISTANT, content, Instant.now(), MessageType.TEXT, 0, null, null);
    }

    /**
     * Create a system message (init, errors, etc.).
     */
    public static ChatMessage system(String content) {
        return new ChatMessage(Role.SYSTEM, content, Instant.now(), MessageType.TEXT, 0, null, null);
    }

    /**
     * Create an error message.
     */
    public static ChatMessage error(String content) {
        return new ChatMessage(Role.SYSTEM, content, Instant.now(), MessageType.ERROR, 0, null, null);
    }

    /**
     * Create a tool use message.
     */
    public static ChatMessage toolUse(String toolName, String input) {
        String content = "Using tool: " + toolName + (input != null && !input.isEmpty() ? "\n" + input : "");
        return new ChatMessage(Role.ASSISTANT, content, Instant.now(), MessageType.TOOL_USE, 0, null, null);
    }

    /**
     * Create a tool result message.
     */
    public static ChatMessage toolResult(String result) {
        return new ChatMessage(Role.SYSTEM, result, Instant.now(), MessageType.TOOL_RESULT, 0, null, null);
    }

    /**
     * Create a result message (end of turn).
     */
    public static ChatMessage result(String content) {
        return new ChatMessage(Role.SYSTEM, content, Instant.now(), MessageType.RESULT, 0, null, null);
    }

    /**
     * Create a copy with metadata (id, file, summary) set.
     * Used by engine when adding messages to conversation.
     */
    public ChatMessage withMeta(int id, String file, String summary) {
        return new ChatMessage(role, content, timestamp, type, id, file, summary);
    }

    /**
     * Check if this is a user message.
     */
    public boolean isUser() {
        return role == Role.USER;
    }

    /**
     * Check if this is an assistant message.
     */
    public boolean isAssistant() {
        return role == Role.ASSISTANT;
    }

    /**
     * Get type as string for JSON serialization.
     */
    public String getTypeString() {
        return switch (type) {
            case TEXT -> role == Role.USER ? "user" : role == Role.ASSISTANT ? "assistant" : "system";
            case TOOL_USE -> "tool_use";
            case TOOL_RESULT -> "tool_result";
            case ERROR -> "error";
            case RESULT -> "result";
        };
    }

    /**
     * Get the summary, or truncated content if summary not set.
     */
    public String getSummaryOrContent(int maxLen) {
        if (summary != null) return summary;
        if (content == null) return "";
        if (content.length() <= maxLen) return content;
        return content.substring(0, maxLen - 3) + "...";
    }
}
