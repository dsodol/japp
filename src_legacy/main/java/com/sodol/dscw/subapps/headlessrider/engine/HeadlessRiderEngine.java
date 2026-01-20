package com.sodol.dscw.subapps.headlessrider.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.dscw.subapps.headlessrider.ChatMessage;
import com.sodol.dscw.subapps.headlessrider.HeadlessRiderSession;
import com.sodol.dscw.subapps.headlessrider.HeadlessRiderSessionStore;
import com.sodol.dscw.subapps.headlessrider.HeadlessRider_CC_ChildProcess;
import com.sodol.dscw.subapps.headlessrider.http.HeadlessRiderHttpEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.sodol.dscw.ContentFrame;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * HeadlessRiderEngine - core logic for Claude Code headless mode.
 *
 * Owns:
 * - Claude Code subprocess (HeadlessRider_CC_ChildProcess)
 * - Session persistence (HeadlessRiderSessionStore)
 * - Conversation state (messages with IDs)
 * - State machine (DISCONNECTED, CONNECTING, READY, BUSY)
 *
 * UI-agnostic. Fires events to listeners. Thread-safe.
 *
 * <h3>HTTP API</h3>
 * This engine can be controlled via HTTP when DSBaseApp is running.
 * The Debug API server (default port 9876) exposes:
 * <ul>
 *   <li>POST /hr/connect - Connect to Claude Code with initial prompt</li>
 *   <li>POST /hr/send - Send a user message</li>
 *   <li>GET /hr/poll?after={id} - Poll for new messages</li>
 *   <li>GET /hr/state - Get current engine state</li>
 *   <li>POST /hr/disconnect - Disconnect</li>
 * </ul>
 *
 * @see HeadlessRiderHttpEndpoint HTTP API implementation
 * @see <a href="https://code.claude.com/docs/en/headless">Claude Code Headless Mode</a>
 */
public class HeadlessRiderEngine {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final String frameId;
    private final ContentFrame ownerFrame;
    private final HeadlessRiderSessionStore sessionStore;
    private final ObjectMapper mapper;
    private final List<EngineListener> listeners;
    private final AtomicInteger messageIdCounter;

    // State
    private volatile EngineState state;
    private Path projectPath;
    private String permissionMode;
    private HeadlessRider_CC_ChildProcess process;
    private HeadlessRiderSession currentSession;
    private final List<HeadlessRiderSession> previousSessions;
    private final List<ChatMessage> conversation;

    // Flag to prevent re-saving messages during session restore
    private volatile boolean restoringSession;

    /**
     * Create an engine instance for test utilities (no frame owner).
     * Threads will use plain Thread instead of DSThread.
     */
    public HeadlessRiderEngine(String frameId) {
        this(frameId, null);
    }

    /**
     * Create an engine instance for a specific frame.
     *
     * @param frameId Unique identifier for this engine instance (used for session storage)
     * @param ownerFrame Frame that owns this engine (for thread ownership), null for test mode
     */
    public HeadlessRiderEngine(String frameId, ContentFrame ownerFrame) {
        this.frameId = frameId;
        this.ownerFrame = ownerFrame;
        this.sessionStore = new HeadlessRiderSessionStore(this.ownerFrame.getApp());
        this.mapper = new ObjectMapper();
        this.listeners = new CopyOnWriteArrayList<>();
        this.messageIdCounter = new AtomicInteger(0);
        this.state = EngineState.DISCONNECTED;
        this.previousSessions = new ArrayList<>();
        this.conversation = new ArrayList<>();
        this.permissionMode = "default";
        this.restoringSession = false;

        // Load existing sessions
        loadSessionHistory();
    }

    // =========================================================================
    // Listener Management
    // =========================================================================

    public void addListener(EngineListener listener) {
        listeners.add(listener);
    }

    public void removeListener(EngineListener listener) {
        listeners.remove(listener);
    }

    private void fireStateChanged(EngineState oldState, EngineState newState) {
        for (EngineListener l : listeners) {
            try {
                l.onStateChanged(oldState, newState);
            } catch (Exception e) {
                log.warn("Listener error in onStateChanged: {}", e.getMessage());
            }
        }
    }

    private void fireMessage(ChatMessage message) {
        for (EngineListener l : listeners) {
            try {
                l.onMessage(message);
            } catch (Exception e) {
                log.warn("Listener error in onMessage: {}", e.getMessage());
            }
        }
    }

    private void fireRawMessage(String json) {
        for (EngineListener l : listeners) {
            try {
                l.onRawMessage(json);
            } catch (Exception e) {
                log.warn("Listener error in onRawMessage: {}", e.getMessage());
            }
        }
    }

    private void fireSessionStarted(String sessionId) {
        for (EngineListener l : listeners) {
            try {
                l.onSessionStarted(sessionId);
            } catch (Exception e) {
                log.warn("Listener error in onSessionStarted: {}", e.getMessage());
            }
        }
    }

    private void fireSessionEnded() {
        for (EngineListener l : listeners) {
            try {
                l.onSessionEnded();
            } catch (Exception e) {
                log.warn("Listener error in onSessionEnded: {}", e.getMessage());
            }
        }
    }

    private void fireError(String error) {
        for (EngineListener l : listeners) {
            try {
                l.onError(error);
            } catch (Exception e) {
                log.warn("Listener error in onError: {}", e.getMessage());
            }
        }
    }

    private void fireQuestionAsked(UserQuestion question) {
        for (EngineListener l : listeners) {
            try {
                l.onQuestionAsked(question);
            } catch (Exception e) {
                log.warn("Listener error in onQuestionAsked: {}", e.getMessage());
            }
        }
    }

    // =========================================================================
    // State Management
    // =========================================================================

    private synchronized void setState(EngineState newState) {
        if (state != newState) {
            EngineState oldState = state;
            state = newState;
            log.debug("State changed: {} -> {}", oldState, newState);
            fireStateChanged(oldState, newState);
        }
    }

    public EngineState getState() {
        return state;
    }

    public String getSessionId() {
        return currentSession != null ? currentSession.getSessionId() : null;
    }

    public Path getSessionPath() {
        if (currentSession == null || frameId == null) return null;
        return sessionStore.getSessionPath(frameId, currentSession);
    }

    public Path getProjectPath() {
        return projectPath;
    }

    public String getFrameId() {
        return frameId;
    }

    /**
     * Check if the subprocess is running.
     */
    public boolean isProcessRunning() {
        return process != null && process.isRunning();
    }

    /**
     * Get an immutable copy of the conversation.
     */
    public List<ChatMessage> getConversation() {
        synchronized (conversation) {
            return Collections.unmodifiableList(new ArrayList<>(conversation));
        }
    }

    /**
     * Get messages since a specific ID.
     */
    public List<ChatMessage> getMessagesSince(int afterId) {
        synchronized (conversation) {
            return conversation.stream()
                .filter(m -> m.id() > afterId)
                .toList();
        }
    }

    /**
     * Get the ID of the last message.
     */
    public int getLastMessageId() {
        synchronized (conversation) {
            return conversation.isEmpty() ? 0 : conversation.get(conversation.size() - 1).id();
        }
    }

    /**
     * Get the message count.
     */
    public int getMessageCount() {
        synchronized (conversation) {
            return conversation.size();
        }
    }

    // =========================================================================
    // Connection Management
    // =========================================================================

    /**
     * Connect to Claude Code process.
     *
     * @param projectPath Working directory for Claude Code
     * @param options Connection options (system prompt, permission mode, resume session)
     */
    public synchronized void connect(Path projectPath, EngineOptions options) {
        if (state != EngineState.DISCONNECTED) {
            log.warn("Cannot connect: state is {}", state);
            return;
        }

        this.projectPath = projectPath.toAbsolutePath().normalize();
        this.permissionMode = options.permissionMode() != null ? options.permissionMode() : "default";

        setState(EngineState.CONNECTING);

        try {
            String resumeId = null;

            // Check if resuming existing session
            if (options.resumeSessionId() != null) {
                resumeId = options.resumeSessionId();
                log.info("Resuming session: {}", resumeId);
            } else if (currentSession != null && currentSession.isActive() && currentSession.getSessionId() != null) {
                // Auto-resume if we have an active session
                resumeId = currentSession.getSessionId();
                log.info("Auto-resuming active session: {}", resumeId);
            } else {
                // Create new session
                currentSession = new HeadlessRiderSession(null, System.currentTimeMillis());
                addSystemMessage("Session started");
                log.info("Created new session");
            }

            process = new HeadlessRider_CC_ChildProcess(
                this.projectPath,
                options.systemPrompt(),
                resumeId,
                permissionMode,
                this::onProcessMessage,
                ownerFrame
            );
            process.start();

            // Send initial prompt via stdin (required when using --input-format stream-json)
            String initialPrompt = options.initialPrompt();
            if (initialPrompt != null && !initialPrompt.isBlank()) {
                process.sendMessage(initialPrompt);
                setState(EngineState.BUSY);
                log.info("Sent initial prompt: {}", truncate(initialPrompt, 50));
            } else {
                setState(EngineState.READY);
            }

            log.info("Connected to Claude Code, projectPath={}", projectPath);

        } catch (IOException e) {
            log.error("Failed to connect: {}", e.getMessage(), e);
            setState(EngineState.DISCONNECTED);
            fireError("Failed to start Claude Code: " + e.getMessage());
        }
    }

    /**
     * Disconnect from Claude Code process.
     * Closes the current session.
     */
    public synchronized void disconnect() {
        if (state == EngineState.DISCONNECTED) {
            return;
        }

        log.info("Disconnecting from Claude Code");

        // Stop process
        if (process != null) {
            process.stop();
            process = null;
        }

        // Close current session
        if (currentSession != null && currentSession.isActive()) {
            currentSession.close();
            saveSession();
            previousSessions.add(currentSession);
            addSystemMessage("Session ended");
            fireSessionEnded();
            currentSession = null;
        }

        setState(EngineState.DISCONNECTED);
    }

    /**
     * Terminate process without closing session.
     * Used when app is closing - session remains active for resume.
     */
    public synchronized void terminate() {
        if (process != null) {
            process.stop();
            process = null;
        }
        setState(EngineState.DISCONNECTED);
    }

    // =========================================================================
    // Message Sending
    // =========================================================================

    /**
     * Send a user message.
     *
     * @param text The user message text
     * @return The message ID, or -1 if send failed
     */
    public synchronized int send(String text) {
        if (state != EngineState.READY) {
            log.warn("Cannot send: state is {}", state);
            return -1;
        }

        if (process == null || !process.isRunning()) {
            log.warn("Cannot send: process not running");
            fireError("Process not running. Click Run to start.");
            return -1;
        }

        // Add user message to conversation
        ChatMessage userMsg = addUserMessage(text);

        // Save to session
        if (currentSession != null) {
            try {
                String userJson = createUserJson(text);
                sessionStore.saveRawMessage(frameId, currentSession, userJson);
            } catch (Exception e) {
                log.warn("Failed to save user message: {}", e.getMessage());
            }
        }

        // Send to process
        try {
            process.sendMessage(text);
            setState(EngineState.BUSY);
            log.debug("Sent message: {}", truncate(text, 50));
            return userMsg.id();
        } catch (IOException e) {
            log.error("Failed to send: {}", e.getMessage(), e);
            fireError("Failed to send: " + e.getMessage());
            return -1;
        }
    }

    private String createUserJson(String text) throws Exception {
        var node = mapper.createObjectNode();
        node.put("type", "user");
        node.put("content", text);
        node.put("timestamp", System.currentTimeMillis());
        return mapper.writeValueAsString(node);
    }

    /**
     * Answer a question from Claude Code's AskUserQuestion tool.
     * Sends a tool_result message via stdin.
     *
     * @param toolUseId The tool_use_id from the question
     * @param selectedLabels The selected option label(s)
     */
    public synchronized void answerQuestion(String toolUseId, List<String> selectedLabels) {
        if (process == null || !process.isRunning()) {
            log.warn("Cannot answer: process not running");
            return;
        }

        try {
            // Build answer text
            String answerText;
            if (selectedLabels.isEmpty()) {
                answerText = "No selection";
            } else if (selectedLabels.size() == 1) {
                answerText = selectedLabels.get(0);
            } else {
                answerText = String.join(", ", selectedLabels);
            }

            process.sendToolResult(toolUseId, answerText);
            log.info("Answered question {}: {}", toolUseId, answerText);
        } catch (IOException e) {
            log.error("Failed to send answer: {}", e.getMessage(), e);
            fireError("Failed to send answer: " + e.getMessage());
        }
    }

    // =========================================================================
    // Process Message Handling
    // =========================================================================

    /**
     * Called from reader thread when message received from Claude Code.
     */
    private void onProcessMessage(JsonNode node) {
        String json = node.toString();

        // Fire raw message event
        fireRawMessage(json);

        // Save raw JSON to session (unless restoring)
        if (currentSession != null && !restoringSession) {
            try {
                sessionStore.saveRawMessage(frameId, currentSession, json);
            } catch (UncheckedIOException e) {
                log.error("Failed to save message: {}", e.getMessage());
                fireError("Failed to save message: " + e.getMessage());
            }
        }

        // Parse and handle
        handleMessage(node, json);
    }

    private void handleMessage(JsonNode node, String rawJson) {
        String type = node.has("type") ? node.get("type").asText() : "";

        switch (type) {
            case "system" -> handleSystemMessage(node);
            case "assistant" -> handleAssistantMessage(node, rawJson);
            case "result" -> handleResultMessage(node);
            case "error" -> handleErrorMessage(node);
            case "user" -> handleRestoredUserMessage(node);
        }
    }

    private void handleSystemMessage(JsonNode node) {
        String subtype = node.has("subtype") ? node.get("subtype").asText() : "";
        if ("init".equals(subtype)) {
            // Capture session ID
            if (node.has("session_id") && currentSession != null) {
                String sid = node.get("session_id").asText();
                if (currentSession.getSessionId() == null) {
                    currentSession.setSessionId(sid);
                    addSystemMessage("Session: " + sid);
                    saveSession();
                    fireSessionStarted(sid);
                    log.info("Session ID captured: {}", sid);
                }
            }
        }
    }

    private void handleAssistantMessage(JsonNode node, String rawJson) {
        if (!node.has("message")) return;
        JsonNode message = node.get("message");
        if (!message.has("content")) return;

        JsonNode content = message.get("content");
        StringBuilder text = new StringBuilder();
        String toolName = null;
        JsonNode askUserBlock = null;

        // Check stop_reason to know if Claude is waiting for tool_result
        String stopReason = message.has("stop_reason") ? message.get("stop_reason").asText() : "";
        boolean waitingForToolResult = "tool_use".equals(stopReason);

        for (JsonNode block : content) {
            String blockType = block.has("type") ? block.get("type").asText() : "";
            if ("text".equals(blockType)) {
                if (text.length() > 0) text.append("\n");
                text.append(block.get("text").asText());
            } else if ("tool_use".equals(blockType)) {
                toolName = block.has("name") ? block.get("name").asText() : "unknown";
                if ("AskUserQuestion".equals(toolName) && waitingForToolResult) {
                    askUserBlock = block;
                }
            }
        }

        if (text.length() > 0) {
            addAssistantMessage(text.toString(), rawJson);
        }
        if (toolName != null) {
            addToolUseMessage(toolName, rawJson);
        }

        // Handle AskUserQuestion specially
        if (askUserBlock != null) {
            handleAskUserQuestion(askUserBlock);
        }
    }

    /**
     * Handle AskUserQuestion tool_use - parse and fire callback.
     */
    private void handleAskUserQuestion(JsonNode block) {
        String toolUseId = block.has("id") ? block.get("id").asText() : null;
        if (toolUseId == null) {
            log.warn("AskUserQuestion missing tool_use id");
            return;
        }

        JsonNode input = block.get("input");
        if (input == null || !input.has("questions")) {
            log.warn("AskUserQuestion missing input.questions");
            return;
        }

        JsonNode questions = input.get("questions");
        if (!questions.isArray() || questions.isEmpty()) {
            log.warn("AskUserQuestion has empty questions array");
            return;
        }

        // Parse first question (typically only one)
        JsonNode q = questions.get(0);
        String question = q.has("question") ? q.get("question").asText() : "";
        String header = q.has("header") ? q.get("header").asText() : "";
        boolean multiSelect = q.has("multiSelect") && q.get("multiSelect").asBoolean();

        List<UserQuestion.Option> options = new ArrayList<>();
        if (q.has("options") && q.get("options").isArray()) {
            for (JsonNode opt : q.get("options")) {
                String label = opt.has("label") ? opt.get("label").asText() : "";
                String desc = opt.has("description") ? opt.get("description").asText() : "";
                options.add(new UserQuestion.Option(label, desc));
            }
        }

        UserQuestion userQuestion = new UserQuestion(toolUseId, question, header, options, multiSelect);
        log.info("AskUserQuestion received: {} ({} options)", question, options.size());
        fireQuestionAsked(userQuestion);
    }

    private void handleResultMessage(JsonNode node) {
        String subtype = node.has("subtype") ? node.get("subtype").asText() : "";
        if ("error".equals(subtype)) {
            String error = node.has("error") ? node.get("error").asText() : "Unknown error";
            addErrorMessage(error);
        } else {
            // Capture session ID from result if not yet captured
            if (node.has("session_id") && currentSession != null && currentSession.getSessionId() == null) {
                String sid = node.get("session_id").asText();
                currentSession.setSessionId(sid);
                saveSession();
                fireSessionStarted(sid);
                log.info("Session ID captured from result: {}", sid);
            }
        }
        setState(EngineState.READY);
    }

    private void handleErrorMessage(JsonNode node) {
        String error = node.has("error") ? node.get("error").asText() : "Unknown error";
        addErrorMessage(error);
        setState(EngineState.READY);
    }

    private void handleRestoredUserMessage(JsonNode node) {
        // User message replayed from session restore
        String content = node.has("content") ? node.get("content").asText() : "";
        if (!content.isEmpty()) {
            addUserMessage(content);
        }
    }

    // =========================================================================
    // Message Creation (with IDs)
    // =========================================================================

    private ChatMessage addUserMessage(String content) {
        int id = messageIdCounter.incrementAndGet();
        String file = currentSession != null ?
            String.format("%04d.json", currentSession.getMessageCount() + 1) : null;
        String summary = truncate(content, 100);

        ChatMessage msg = ChatMessage.user(content).withMeta(id, file, summary);
        synchronized (conversation) {
            conversation.add(msg);
        }
        fireMessage(msg);
        return msg;
    }

    private ChatMessage addAssistantMessage(String content, String rawJson) {
        int id = messageIdCounter.incrementAndGet();
        String file = currentSession != null ?
            String.format("%04d.json", currentSession.getMessageCount()) : null;
        String summary = truncate(content, 100);

        ChatMessage msg = ChatMessage.assistant(content).withMeta(id, file, summary);
        synchronized (conversation) {
            conversation.add(msg);
        }
        fireMessage(msg);
        return msg;
    }

    private ChatMessage addToolUseMessage(String toolName, String rawJson) {
        int id = messageIdCounter.incrementAndGet();
        String file = currentSession != null ?
            String.format("%04d.json", currentSession.getMessageCount()) : null;
        String summary = "Tool: " + toolName;

        ChatMessage msg = ChatMessage.toolUse(toolName, "").withMeta(id, file, summary);
        synchronized (conversation) {
            conversation.add(msg);
        }
        fireMessage(msg);
        return msg;
    }

    private ChatMessage addSystemMessage(String content) {
        int id = messageIdCounter.incrementAndGet();
        String summary = truncate(content, 100);

        ChatMessage msg = ChatMessage.system(content).withMeta(id, null, summary);
        synchronized (conversation) {
            conversation.add(msg);
        }
        fireMessage(msg);
        return msg;
    }

    private ChatMessage addErrorMessage(String content) {
        int id = messageIdCounter.incrementAndGet();
        String summary = truncate(content, 100);

        ChatMessage msg = ChatMessage.error(content).withMeta(id, null, summary);
        synchronized (conversation) {
            conversation.add(msg);
        }
        fireMessage(msg);
        return msg;
    }

    // =========================================================================
    // Session Management
    // =========================================================================

    /**
     * Load session history from disk.
     */
    private void loadSessionHistory() {
        if (frameId == null) return;

        List<HeadlessRiderSession> allSessions = sessionStore.loadAll(frameId);
        restoringSession = true;

        try {
            for (HeadlessRiderSession session : allSessions) {
                List<String> rawMessages = sessionStore.loadRawMessages(frameId, session);

                if (session.isActive()) {
                    currentSession = session;
                    // Replay messages
                    for (String rawJson : rawMessages) {
                        try {
                            JsonNode node = mapper.readTree(rawJson);
                            handleMessage(node, rawJson);
                        } catch (Exception e) {
                            log.warn("Failed to parse stored message: {}", e.getMessage());
                        }
                    }
                } else {
                    previousSessions.add(session);
                    // Replay messages for history
                    for (String rawJson : rawMessages) {
                        try {
                            JsonNode node = mapper.readTree(rawJson);
                            handleMessage(node, rawJson);
                        } catch (Exception e) {
                            log.warn("Failed to parse stored message: {}", e.getMessage());
                        }
                    }
                }
            }
        } finally {
            restoringSession = false;
        }

        log.info("Loaded {} previous sessions, currentSession={}",
            previousSessions.size(), currentSession != null ? "active" : "null");
    }

    private void saveSession() {
        if (currentSession == null || frameId == null) return;
        try {
            sessionStore.save(frameId, currentSession);
        } catch (UncheckedIOException e) {
            log.error("Failed to save session: {}", e.getMessage());
            fireError("Failed to save session: " + e.getMessage());
        }
    }

    /**
     * Start a new session (closes current if active).
     */
    public synchronized void newSession() {
        if (state != EngineState.DISCONNECTED) {
            disconnect();
        } else if (currentSession != null && currentSession.isActive()) {
            currentSession.close();
            saveSession();
            previousSessions.add(currentSession);
            fireSessionEnded();
            currentSession = null;
        }
        addSystemMessage("Ready for new session.");
    }

    /**
     * Close the current session.
     */
    public synchronized void closeSession() {
        if (currentSession != null && currentSession.isActive()) {
            disconnect();
            addSystemMessage("Session closed.");
        }
    }

    /**
     * Delete all previous (closed) sessions.
     */
    public void clearPreviousSessions() {
        sessionStore.deletePrevious(frameId);
        previousSessions.clear();
        addSystemMessage("Previous sessions cleared.");
    }

    /**
     * Delete all session data.
     */
    public synchronized void deleteAllSessions() {
        disconnect();
        sessionStore.deleteAll(frameId);
        currentSession = null;
        previousSessions.clear();
        synchronized (conversation) {
            conversation.clear();
        }
        messageIdCounter.set(0);
        addSystemMessage("All session data deleted.");
    }

    /**
     * Set permission mode. If connected, will restart with new mode.
     */
    public synchronized void setPermissionMode(String mode) {
        if (mode.equals(permissionMode)) return;
        permissionMode = mode;
        log.info("Permission mode changed to: {}", mode);

        // If connected, restart with new mode
        if (state != EngineState.DISCONNECTED && process != null && process.isRunning()) {
            String sessionId = process.getSessionId();
            if (sessionId != null) {
                process.stop();
                setState(EngineState.DISCONNECTED);
                connect(projectPath, EngineOptions.resume(sessionId, mode, "continue"));
            }
        }
    }

    public String getPermissionMode() {
        return permissionMode;
    }

    // =========================================================================
    // Utilities
    // =========================================================================

    private String truncate(String s, int maxLen) {
        if (s == null) return "";
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen - 3) + "...";
    }
}
