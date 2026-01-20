package com.sodol.dscw.subapps.headlessrider.engine;

import com.sodol.dscw.subapps.headlessrider.ChatMessage;

/**
 * Listener interface for HeadlessRiderEngine events.
 * All methods have default no-op implementations.
 * Callbacks are invoked from the process reader thread - UI code must marshal to UI thread.
 */
public interface EngineListener {

    /**
     * Called when engine state changes.
     */
    default void onStateChanged(EngineState oldState, EngineState newState) {}

    /**
     * Called when a parsed message is added to the conversation.
     */
    default void onMessage(ChatMessage message) {}

    /**
     * Called with raw JSON for logging/debugging.
     */
    default void onRawMessage(String json) {}

    /**
     * Called when a session ID is received from Claude Code.
     */
    default void onSessionStarted(String sessionId) {}

    /**
     * Called when the current session ends.
     */
    default void onSessionEnded() {}

    /**
     * Called when an error occurs.
     */
    default void onError(String error) {}

    /**
     * Called when Claude Code asks a question via AskUserQuestion tool.
     * The listener should display the question to the user, get their selection,
     * and call engine.answerQuestion() with the response.
     *
     * @param question The question with options and tool_use_id
     */
    default void onQuestionAsked(UserQuestion question) {}
}
