package com.sodol.dscw.mcp.tools.conversation_tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedWriter;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Manages three-way conversation sessions between human, Claude Code, and Claude.ai.
 *
 * <p>Storage structure:
 * <pre>
 *   data_runtime/conversation/
 *   ├── session.json      ← Current session state
 *   └── messages.jsonl    ← Append-only message log
 * </pre>
 *
 * <p>Thread-safe for concurrent access from stdio and HTTP servers.
 * Singleton pattern - use {@link #getInstance(Path)} to get/create instance.
 */
public class ConversationManager {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    // Singleton instance
    private static ConversationManager instance;
    private static final Object instanceLock = new Object();

    // Rate limiting
    private static final long BASE_SEND_INTERVAL_MS = 1500;
    private static final long INTERVAL_VARIANCE_MS = 500;
    private static final ConcurrentHashMap<String, Long> lastSendTimeByFrom = new ConcurrentHashMap<>();

    private final Path storageDir;
    private final Path sessionFile;
    private final Path messagesFile;

    // In-memory cache of current session (lazy loaded)
    private ObjectNode sessionCache;
    private final Object sessionLock = new Object();

    /**
     * Get or create the singleton ConversationManager instance.
     */
    public static ConversationManager getInstance(Path workingDir) {
        synchronized (instanceLock) {
            if (instance == null) {
                instance = new ConversationManager(workingDir);
            }
            return instance;
        }
    }

    private ConversationManager(Path workingDir) {
        this.storageDir = workingDir.resolve("data_runtime").resolve("conversation");
        this.sessionFile = storageDir.resolve("session.json");
        this.messagesFile = storageDir.resolve("messages.jsonl");
        log.debug("ConversationManager initialized: {}", storageDir);
    }

    /**
     * Start a new conversation session.
     */
    public ObjectNode startSession(String name) throws IOException {
        synchronized (sessionLock) {
            Files.createDirectories(storageDir);

            String sessionId = UUID.randomUUID().toString().substring(0, 8);
            String timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now());

            ObjectNode session = JSON.createObjectNode();
            session.put("session_id", sessionId);
            if (name != null && !name.isEmpty()) {
                session.put("name", name);
            }
            session.put("created", timestamp);
            session.put("last_activity", timestamp);

            ObjectNode participants = JSON.createObjectNode();
            session.set("participants", participants);

            Files.writeString(sessionFile, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(session));
            Files.writeString(messagesFile, "");

            sessionCache = session;
            log.info("Started conversation session: {} (name: {})", sessionId, name);

            ObjectNode result = JSON.createObjectNode();
            result.put("session_id", sessionId);
            result.put("created", timestamp);
            return result;
        }
    }

    /**
     * Join an existing conversation session.
     */
    public ObjectNode joinSession(String sessionId, String participant) throws IOException {
        synchronized (sessionLock) {
            ObjectNode session = loadSession();
            if (session == null) {
                throw new IllegalStateException("No active session");
            }

            String currentId = session.get("session_id").asText();
            if (!currentId.equals(sessionId)) {
                throw new IllegalArgumentException("Session ID mismatch. Active: " + currentId + ", requested: " + sessionId);
            }

            String timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now());
            ObjectNode participants = (ObjectNode) session.get("participants");
            ObjectNode participantInfo = JSON.createObjectNode();
            participantInfo.put("joined", timestamp);
            participantInfo.put("last_seen_id", 0);
            participants.set(participant, participantInfo);

            session.put("last_activity", timestamp);

            Files.writeString(sessionFile, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(session));
            sessionCache = session;

            int messageCount = countMessages();

            log.info("Participant joined session {}: {}", sessionId, participant);

            ObjectNode result = JSON.createObjectNode();
            result.put("joined", true);
            result.put("session_id", sessionId);

            ArrayNode participantList = JSON.createArrayNode();
            participants.fieldNames().forEachRemaining(participantList::add);
            result.set("participants", participantList);
            result.put("message_count", messageCount);

            return result;
        }
    }

    /**
     * Send a message to the conversation.
     */
    public ObjectNode sendMessage(String text, String from, String to) throws IOException, InterruptedException {
        applyRateLimit(from);

        synchronized (sessionLock) {
            ObjectNode session = loadSession();
            if (session == null) {
                throw new IllegalStateException("No active session");
            }

            int messageId = countMessages() + 1;
            String timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now());

            ObjectNode message = JSON.createObjectNode();
            message.put("id", messageId);
            message.put("from", from);
            message.put("text", text);
            message.put("ts", timestamp);
            if (to != null && !to.isEmpty()) {
                message.put("to", to);
            }

            try (BufferedWriter writer = Files.newBufferedWriter(messagesFile,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
                writer.write(JSON.writeValueAsString(message));
                writer.newLine();
            }

            session.put("last_activity", timestamp);
            Files.writeString(sessionFile, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(session));
            sessionCache = session;

            log.debug("Message sent: id={}, from={}, length={}", messageId, from, text.length());

            ObjectNode result = JSON.createObjectNode();
            result.put("id", messageId);
            result.put("sent", true);
            return result;
        }
    }

    /**
     * Apply rate limiting for the given sender.
     */
    private void applyRateLimit(String from) throws InterruptedException {
        long now = System.currentTimeMillis();

        long interval = BASE_SEND_INTERVAL_MS +
            ThreadLocalRandom.current().nextLong(-INTERVAL_VARIANCE_MS, INTERVAL_VARIANCE_MS + 1);

        Long previousSendTime = lastSendTimeByFrom.put(from, now);

        if (previousSendTime != null) {
            long elapsed = now - previousSendTime;
            long waitTime = interval - elapsed;

            if (waitTime > 0) {
                log.debug("Rate limiting {}: waiting {}ms (interval={}ms)", from, waitTime, interval);
                Thread.sleep(waitTime);
                lastSendTimeByFrom.put(from, System.currentTimeMillis());
            }
        }
    }

    /**
     * Read messages from the conversation.
     */
    public ObjectNode readMessages(int afterId, int limit) throws IOException {
        synchronized (sessionLock) {
            ObjectNode session = loadSession();
            if (session == null) {
                throw new IllegalStateException("No active session");
            }

            List<ObjectNode> messages = loadMessages();
            ArrayNode resultMessages = JSON.createArrayNode();
            int lastId = afterId;

            int count = 0;
            for (ObjectNode msg : messages) {
                int id = msg.get("id").asInt();
                if (id > afterId && count < limit) {
                    resultMessages.add(msg);
                    lastId = id;
                    count++;
                }
            }

            ObjectNode result = JSON.createObjectNode();
            result.set("messages", resultMessages);
            result.put("last_id", lastId);

            log.trace("Read messages: after_id={}, returned={}", afterId, count);
            return result;
        }
    }

    /**
     * Get session status.
     */
    public ObjectNode getStatus() throws IOException {
        synchronized (sessionLock) {
            ObjectNode session = loadSession();
            if (session == null) {
                ObjectNode result = JSON.createObjectNode();
                result.put("active", false);
                return result;
            }

            int messageCount = countMessages();

            ObjectNode result = JSON.createObjectNode();
            result.put("session_id", session.get("session_id").asText());
            result.put("active", true);

            if (session.has("name")) {
                result.put("name", session.get("name").asText());
            }

            ArrayNode participantList = JSON.createArrayNode();
            ObjectNode participants = (ObjectNode) session.get("participants");
            participants.fieldNames().forEachRemaining(participantList::add);
            result.set("participants", participantList);

            result.put("message_count", messageCount);
            result.put("last_activity", session.get("last_activity").asText());

            return result;
        }
    }

    /**
     * Leave the conversation session.
     */
    public ObjectNode leaveSession(String participant) throws IOException {
        synchronized (sessionLock) {
            ObjectNode session = loadSession();
            if (session == null) {
                throw new IllegalStateException("No active session");
            }

            ObjectNode participants = (ObjectNode) session.get("participants");
            participants.remove(participant);

            String timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now());
            session.put("last_activity", timestamp);
            Files.writeString(sessionFile, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(session));
            sessionCache = session;

            log.info("Participant left session: {}", participant);

            ObjectNode result = JSON.createObjectNode();
            result.put("left", true);
            return result;
        }
    }

    // === Private helpers ===

    private ObjectNode loadSession() throws IOException {
        if (sessionCache != null) {
            return sessionCache;
        }
        if (!Files.exists(sessionFile)) {
            return null;
        }
        String content = Files.readString(sessionFile);
        sessionCache = (ObjectNode) JSON.readTree(content);
        return sessionCache;
    }

    private List<ObjectNode> loadMessages() throws IOException {
        List<ObjectNode> messages = new ArrayList<>();
        if (!Files.exists(messagesFile)) {
            return messages;
        }
        for (String line : Files.readAllLines(messagesFile)) {
            if (!line.isBlank()) {
                messages.add((ObjectNode) JSON.readTree(line));
            }
        }
        return messages;
    }

    private int countMessages() throws IOException {
        if (!Files.exists(messagesFile)) {
            return 0;
        }
        return (int) Files.lines(messagesFile).filter(line -> !line.isBlank()).count();
    }
}
