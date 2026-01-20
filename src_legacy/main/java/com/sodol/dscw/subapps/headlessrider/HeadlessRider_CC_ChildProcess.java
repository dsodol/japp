package com.sodol.dscw.subapps.headlessrider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import com.sodol.dscw.ContentFrame;
import com.sodol.dscw.DSThread;

/**
 * Wrapper for Claude Code subprocess in headless mode.
 * Handles spawning, stdin/stdout communication, and lifecycle management.
 *
 * @see <a href="https://code.claude.com/docs/en/headless">Claude Code Headless Mode</a>
 */
public class HeadlessRider_CC_ChildProcess {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String CLAUDE_COMMAND = "claude";
    private static final int SHUTDOWN_TIMEOUT_SECONDS = 2;

    private final Path workingDirectory;
    private final String systemPrompt;
    private final String resumeSessionId;
    private final String permissionMode;  // "default", "plan", "acceptEdits"
    private final ObjectMapper mapper;
    private final Consumer<JsonNode> messageHandler;
    private final ContentFrame ownerFrame;

    private Process process;
    private BufferedWriter stdin;
    private BufferedReader stdout;
    private Thread readerThread;
    private volatile boolean running;
    private String sessionId;
    private String commandString;

    /**
     * Create a new process wrapper.
     *
     * Per CLI reference: when using --input-format stream-json, the -p flag takes no prompt argument.
     * The initial prompt must be sent via stdin using sendMessage() after start().
     *
     * @param workingDirectory The project directory to run Claude Code in
     * @param systemPrompt     Custom system prompt (--system-prompt flag), may be null
     * @param resumeSessionId  Session ID to resume (--resume flag), may be null for new session
     * @param permissionMode   Permission mode: "default", "plan", or "acceptEdits"
     * @param messageHandler   Callback for received JSON messages (called from reader thread)
     * @param ownerFrame       Frame that owns this process (for thread ownership)
     * @see <a href="https://code.claude.com/docs/en/cli-reference">CLI Reference</a>
     */
    public HeadlessRider_CC_ChildProcess(Path workingDirectory, String systemPrompt,
                             String resumeSessionId, String permissionMode,
                             Consumer<JsonNode> messageHandler, ContentFrame ownerFrame) {
        this.workingDirectory = workingDirectory;
        this.systemPrompt = systemPrompt;
        this.resumeSessionId = resumeSessionId;
        this.permissionMode = permissionMode;
        this.messageHandler = messageHandler;
        this.ownerFrame = ownerFrame;
        this.mapper = new ObjectMapper();
    }

    /**
     * Start the Claude Code process.
     *
     * @throws IOException if process fails to start
     */
    public synchronized void start() throws IOException {
        if (running) {
            throw new IllegalStateException("Process already running");
        }

        List<String> command = buildCommand();
        commandString = String.join(" ", command);
        log.info("Starting Claude Code: {}", commandString);

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(workingDirectory.toFile());
        pb.redirectErrorStream(true);  // Merge stderr into stdout

        process = pb.start();
        stdin = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        stdout = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));

        running = true;

        // Start reader thread
        if (ownerFrame != null) {
            readerThread = new DSThread(ownerFrame, this::readLoop, "CC-Reader");
        } else {
            // Test mode - use plain Thread
            readerThread = new Thread(this::readLoop, "CC-Reader");
            readerThread.setDaemon(true);
        }
        readerThread.start();

        log.info("Claude Code started, PID: {}", process.pid());
    }

    private List<String> buildCommand() {
        List<String> cmd = new ArrayList<>();
        cmd.add(CLAUDE_COMMAND);
        cmd.add("-p");  // Print mode - no prompt arg when using --input-format stream-json
        cmd.add("--output-format");
        cmd.add("stream-json");
        cmd.add("--input-format");
        cmd.add("stream-json");
        cmd.add("--verbose");
        cmd.add("--max-turns");
        cmd.add("50");

        // Note: --allowedTools removed. Permission mode handles tool access.

        // Add system prompt if provided
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            cmd.add("--system-prompt");
            cmd.add(systemPrompt);
        }

        // Add resume session if provided
        if (resumeSessionId != null && !resumeSessionId.isBlank()) {
            cmd.add("--resume");
            cmd.add(resumeSessionId);
        }

        // Add permission mode (always explicit)
        cmd.add("--permission-mode");
        cmd.add(permissionMode != null ? permissionMode : "default");

        return cmd;
    }

    /**
     * Send a user message to Claude Code.
     *
     * @param text The user's message text
     * @throws IOException if write fails
     */
    public synchronized void sendMessage(String text) throws IOException {
        if (!running || stdin == null) {
            throw new IllegalStateException("Process not running");
        }

        // Build JSON message
        ObjectNode message = mapper.createObjectNode();
        message.put("type", "user");

        ObjectNode innerMessage = mapper.createObjectNode();
        innerMessage.put("role", "user");

        ArrayNode content = mapper.createArrayNode();
        ObjectNode textBlock = mapper.createObjectNode();
        textBlock.put("type", "text");
        textBlock.put("text", text);
        content.add(textBlock);
        innerMessage.set("content", content);

        message.set("message", innerMessage);

        String json = mapper.writeValueAsString(message);
        log.trace("Sending: {}", json);

        stdin.write(json);
        stdin.newLine();
        stdin.flush();
    }

    /**
     * Send a tool_result to Claude Code (response to a tool_use).
     * Used for answering AskUserQuestion and other interactive tools.
     *
     * @param toolUseId The tool_use_id to respond to
     * @param result The result content (e.g., selected option label)
     * @throws IOException if write fails
     */
    public synchronized void sendToolResult(String toolUseId, String result) throws IOException {
        if (!running || stdin == null) {
            throw new IllegalStateException("Process not running");
        }

        // Build tool_result JSON message
        // Format: {"type":"tool_result","tool_use_id":"...","content":"..."}
        ObjectNode message = mapper.createObjectNode();
        message.put("type", "tool_result");
        message.put("tool_use_id", toolUseId);
        message.put("content", result);

        String json = mapper.writeValueAsString(message);
        log.debug("Sending tool_result: {}", json);

        stdin.write(json);
        stdin.newLine();
        stdin.flush();
    }

    /**
     * Reader loop running in background thread.
     */
    private void readLoop() {
        try {
            String line;
            while (running && (line = stdout.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }

                try {
                    JsonNode node = mapper.readTree(line);
                    log.trace("Received: {}", line);

                    // Extract session ID from result messages
                    if (node.has("type") && "result".equals(node.get("type").asText())) {
                        if (node.has("session_id")) {
                            sessionId = node.get("session_id").asText();
                            log.info("Session ID: {}", sessionId);
                        }
                    }

                    // Dispatch to handler
                    if (messageHandler != null) {
                        messageHandler.accept(node);
                    }
                } catch (Exception e) {
                    log.warn("Failed to parse JSON: {}", line, e);
                }
            }
        } catch (IOException e) {
            if (running) {
                log.error("Reader thread error: {}", e.getMessage(), e);
            }
        } finally {
            running = false;
            log.info("Reader thread exiting");
        }
    }

    /**
     * Stop the process. Attempts graceful shutdown first, then force kills after 100ms.
     */
    public synchronized void stop() {
        if (!running && process == null) {
            return;
        }

        running = false;
        log.info("Stopping Claude Code process");

        // 1. Close stdin to signal EOF (graceful shutdown)
        if (stdin != null) {
            try {
                stdin.close();
            } catch (IOException e) {
                log.debug("Error closing stdin: {}", e.getMessage());
            }
        }

        // 2. Wait up to 100ms for graceful exit
        if (process != null && process.isAlive()) {
            try {
                boolean exited = process.waitFor(100, TimeUnit.MILLISECONDS);
                if (exited) {
                    log.info("Process exited gracefully");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        // 3. Force kill if still alive
        if (process != null && process.isAlive()) {
            log.info("Force killing process tree");
            ProcessHandle handle = process.toHandle();

            handle.descendants().forEach(child -> {
                log.debug("Killing child process: PID {}", child.pid());
                child.destroyForcibly();
            });

            process.destroyForcibly();
        }

        // 4. Close stdout (unblocks reader thread)
        if (stdout != null) {
            try {
                stdout.close();
            } catch (IOException e) {
                log.debug("Error closing stdout: {}", e.getMessage());
            }
        }

        // 5. Interrupt reader thread
        if (readerThread != null && readerThread.isAlive()) {
            readerThread.interrupt();
        }

        process = null;
        stdin = null;
        stdout = null;
        readerThread = null;

        log.info("Claude Code process stopped");
    }

    /**
     * Check if the process is currently running.
     */
    public boolean isRunning() {
        return running && process != null && process.isAlive();
    }

    /**
     * Get the session ID (available after first result message).
     */
    public String getSessionId() {
        return sessionId;
    }

    /**
     * Get the working directory.
     */
    public Path getWorkingDirectory() {
        return workingDirectory;
    }

    /**
     * Get the command string used to start the process.
     */
    public String getCommandString() {
        return commandString;
    }

    /**
     * Get the permission mode.
     */
    public String getPermissionMode() {
        return permissionMode;
    }
}
