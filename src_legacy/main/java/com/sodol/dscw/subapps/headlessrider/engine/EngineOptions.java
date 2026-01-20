package com.sodol.dscw.subapps.headlessrider.engine;

/**
 * Options for connecting the engine to a Claude Code process.
 *
 * @param systemPrompt     Custom system prompt (--system-prompt flag), may be null
 * @param permissionMode   Permission mode: "default", "plan", or "acceptEdits"
 * @param resumeSessionId  Session ID to resume (--resume flag), null for new session
 * @param initialPrompt    Initial prompt sent via stdin after process starts (required)
 * @see <a href="https://code.claude.com/docs/en/cli-reference">CLI Reference</a>
 */
public record EngineOptions(
    String systemPrompt,
    String permissionMode,
    String resumeSessionId,
    String initialPrompt
) {

    /**
     * Create options for a new session with default permission mode.
     *
     * @param initialPrompt The initial prompt to send via stdin
     */
    public static EngineOptions withInitialPrompt(String initialPrompt) {
        return new EngineOptions(null, "default", null, initialPrompt);
    }

    /**
     * Create options with a system prompt.
     *
     * @param systemPrompt  Custom system prompt (--system-prompt flag)
     * @param initialPrompt The initial prompt to send via stdin
     */
    public static EngineOptions withSystemPrompt(String systemPrompt, String initialPrompt) {
        return new EngineOptions(systemPrompt, "default", null, initialPrompt);
    }

    /**
     * Create options to resume an existing session.
     *
     * @param sessionId     Session ID to resume
     * @param initialPrompt The initial prompt to send via stdin
     */
    public static EngineOptions resume(String sessionId, String initialPrompt) {
        return new EngineOptions(null, "default", sessionId, initialPrompt);
    }

    /**
     * Create options to resume with a specific permission mode.
     *
     * @param sessionId      Session ID to resume
     * @param permissionMode Permission mode: "default", "plan", or "acceptEdits"
     * @param initialPrompt  The initial prompt to send via stdin
     */
    public static EngineOptions resume(String sessionId, String permissionMode, String initialPrompt) {
        return new EngineOptions(null, permissionMode, sessionId, initialPrompt);
    }
}
