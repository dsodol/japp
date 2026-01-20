package com.sodol.dscw.subapps.kleopatra;

/**
 * Represents a single message in the conversation.
 */
public record ChatMessage(
    String role,      // "user" or "assistant"
    String content,   // Message text
    long timestamp    // When message was sent/received
) {
    public static ChatMessage user(String content) {
        return new ChatMessage("user", content, System.currentTimeMillis());
    }

    public static ChatMessage assistant(String content) {
        return new ChatMessage("assistant", content, System.currentTimeMillis());
    }
}
