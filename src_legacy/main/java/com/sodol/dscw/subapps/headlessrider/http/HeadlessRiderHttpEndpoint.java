package com.sodol.dscw.subapps.headlessrider.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.sodol.dscw.debug_api.HttpHelpers;
import com.sodol.dscw.subapps.headlessrider.ChatMessage;
import com.sodol.dscw.subapps.headlessrider.HeadlessRiderFrame;
import com.sodol.dscw.subapps.headlessrider.HeadlessRiderSubapp;
import com.sodol.dscw.subapps.headlessrider.engine.EngineListener;
import com.sodol.dscw.subapps.headlessrider.engine.EngineOptions;
import com.sodol.dscw.subapps.headlessrider.engine.EngineState;
import com.sodol.dscw.subapps.headlessrider.engine.HeadlessRiderEngine;
import com.sodol.dscw.subapps.headlessrider.engine.UserQuestion;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HTTP API for HeadlessRiderEngine.
 *
 * Provides polling-based endpoints for controlling Claude Code headless mode
 * without UI. Registered with DebugApiServer (default port 9876).
 *
 * <h3>Endpoints</h3>
 * <ul>
 *   <li>POST /hr/connect - Connect to Claude Code with initial prompt</li>
 *   <li>POST /hr/send - Send a user message</li>
 *   <li>GET /hr/poll?after={id} - Poll for new messages (includes pendingQuestion if any)</li>
 *   <li>GET /hr/state - Get current engine state</li>
 *   <li>POST /hr/answer - Answer a pending question from AskUserQuestion tool</li>
 *   <li>POST /hr/disconnect - Disconnect</li>
 * </ul>
 *
 * <h3>Usage Example</h3>
 * <pre>{@code
 * # Connect with initial prompt
 * curl -X POST http://localhost:9876/hr/connect \
 *   -H "Content-Type: application/json" \
 *   -d '{"projectPath":"C:/myproject", "initialPrompt":"Hello"}'
 *
 * # Poll for messages
 * curl http://localhost:9876/hr/poll?after=0
 *
 * # Send follow-up message
 * curl -X POST http://localhost:9876/hr/send \
 *   -H "Content-Type: application/json" \
 *   -d '{"message":"Continue"}'
 *
 * # Disconnect
 * curl -X POST http://localhost:9876/hr/disconnect
 * }</pre>
 *
 * @see HeadlessRiderEngine The engine this API controls
 * @see com.sodol.dscw.debug_api.DebugApiServer Debug API server
 */
public class HeadlessRiderHttpEndpoint {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // App reference for accessing subapps
    private static com.sodol.dscw.App app;

    // The engine instance for HTTP API (separate from UI frames)
    private static HeadlessRiderEngine httpEngine;

    // Pending question from AskUserQuestion tool (waiting for answer via /hr/answer)
    private static volatile UserQuestion pendingQuestion;

    /**
     * Register all HeadlessRider endpoints with the Debug API server.
     */
    public static void register(HttpServer server, com.sodol.dscw.App appInstance) {
        app = appInstance;
        server.createContext("/hr/connect", HeadlessRiderHttpEndpoint::handleConnect);
        server.createContext("/hr/send", HeadlessRiderHttpEndpoint::handleSend);
        server.createContext("/hr/disconnect", HeadlessRiderHttpEndpoint::handleDisconnect);
        server.createContext("/hr/state", HeadlessRiderHttpEndpoint::handleState);
        server.createContext("/hr/poll", HeadlessRiderHttpEndpoint::handlePoll);
        server.createContext("/hr/answer", HeadlessRiderHttpEndpoint::handleAnswer);
        log.info("Registered HeadlessRider HTTP endpoints");
    }

    /**
     * Get or create the HTTP engine instance.
     */
    private static synchronized HeadlessRiderEngine getOrCreateEngine() {
        if (httpEngine == null) {
            // Get API frame from subapp for thread ownership
            HeadlessRiderSubapp subapp = app.getSubappManager().getSubapp(HeadlessRiderSubapp.class);
            HeadlessRiderFrame apiFrame = subapp.getOrCreateApiFrame();

            httpEngine = new HeadlessRiderEngine("http-api", apiFrame);
            // Add listener to capture questions
            httpEngine.addListener(new EngineListener() {
                @Override
                public void onQuestionAsked(UserQuestion question) {
                    pendingQuestion = question;
                    log.info("HTTP API received question: {}", question.question());
                }
            });
            log.info("Created HTTP API engine");
        }
        return httpEngine;
    }

    /**
     * POST /hr/connect
     * Body: {"projectPath": "...", "initialPrompt": "...", "systemPrompt": "...", "permissionMode": "default"}
     *
     * The initialPrompt is sent via stdin after the process starts (required for --input-format stream-json).
     *
     * @see <a href="https://code.claude.com/docs/en/cli-reference">CLI Reference</a>
     */
    public static void handleConnect(HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;

        try {
            JsonNode body = HttpHelpers.parseBody(exchange);

            String projectPath = body.has("projectPath") ? body.get("projectPath").asText() : null;
            if (projectPath == null || projectPath.isEmpty()) {
                HttpHelpers.sendResponse(exchange, 400,
                    HttpHelpers.errorResponse("projectPath is required"));
                return;
            }

            String initialPrompt = body.has("initialPrompt") ? body.get("initialPrompt").asText() : null;
            if (initialPrompt == null || initialPrompt.isEmpty()) {
                HttpHelpers.sendResponse(exchange, 400,
                    HttpHelpers.errorResponse("initialPrompt is required (sent via stdin after process starts)"));
                return;
            }

            String systemPrompt = body.has("systemPrompt") ? body.get("systemPrompt").asText() : null;
            String permissionMode = body.has("permissionMode") ? body.get("permissionMode").asText() : "default";
            String resumeSessionId = body.has("resumeSessionId") ? body.get("resumeSessionId").asText() : null;

            HeadlessRiderEngine engine = getOrCreateEngine();

            if (engine.getState() != EngineState.DISCONNECTED) {
                HttpHelpers.sendResponse(exchange, 400,
                    HttpHelpers.errorResponse("Already connected. Disconnect first."));
                return;
            }

            EngineOptions options = new EngineOptions(systemPrompt, permissionMode, resumeSessionId, initialPrompt);
            engine.connect(Path.of(projectPath), options);

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("state", engine.getState().name());
            data.put("projectPath", projectPath);

            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(data));
            log.info("HTTP API connected to: {}", projectPath);

        } catch (Exception e) {
            log.error("Connect error: {}", e.getMessage(), e);
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }

    /**
     * POST /hr/send
     * Body: {"message": "..."}
     */
    public static void handleSend(HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;

        try {
            JsonNode body = HttpHelpers.parseBody(exchange);

            String message = body.has("message") ? body.get("message").asText() : null;
            if (message == null || message.isEmpty()) {
                HttpHelpers.sendResponse(exchange, 400,
                    HttpHelpers.errorResponse("message is required"));
                return;
            }

            HeadlessRiderEngine engine = getOrCreateEngine();

            if (engine.getState() != EngineState.READY) {
                HttpHelpers.sendResponse(exchange, 400,
                    HttpHelpers.errorResponse("Engine not ready. State: " + engine.getState()));
                return;
            }

            int messageId = engine.send(message);

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("messageId", messageId);
            data.put("state", engine.getState().name());

            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(data));
            log.debug("HTTP API sent message, id={}", messageId);

        } catch (Exception e) {
            log.error("Send error: {}", e.getMessage(), e);
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }

    /**
     * POST /hr/disconnect
     */
    public static void handleDisconnect(HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;

        try {
            HeadlessRiderEngine engine = getOrCreateEngine();
            engine.disconnect();

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("state", engine.getState().name());

            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(data));
            log.info("HTTP API disconnected");

        } catch (Exception e) {
            log.error("Disconnect error: {}", e.getMessage(), e);
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }

    /**
     * GET /hr/state
     */
    public static void handleState(HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "GET")) return;

        try {
            HeadlessRiderEngine engine = getOrCreateEngine();

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("state", engine.getState().name());
            data.put("sessionId", engine.getSessionId());
            data.put("messageCount", engine.getMessageCount());
            data.put("lastMessageId", engine.getLastMessageId());

            Path sessionPath = engine.getSessionPath();
            if (sessionPath != null) {
                data.put("sessionPath", sessionPath.toString());
            }

            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(data));

        } catch (Exception e) {
            log.error("State error: {}", e.getMessage(), e);
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }

    /**
     * GET /hr/poll?after={id}
     *
     * Returns messages since the given ID, plus current state and session path.
     */
    public static void handlePoll(HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "GET")) return;

        try {
            // Parse query parameter
            String query = exchange.getRequestURI().getQuery();
            int afterId = 0;
            if (query != null) {
                for (String param : query.split("&")) {
                    String[] kv = param.split("=");
                    if (kv.length == 2 && "after".equals(kv[0])) {
                        afterId = Integer.parseInt(kv[1]);
                    }
                }
            }

            HeadlessRiderEngine engine = getOrCreateEngine();
            List<ChatMessage> newMessages = engine.getMessagesSince(afterId);

            // Build response
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("state", engine.getState().name());
            data.put("sessionId", engine.getSessionId());

            Path sessionPath = engine.getSessionPath();
            if (sessionPath != null) {
                data.put("sessionPath", sessionPath.toString());
            }

            // Convert messages to summary format
            List<Map<String, Object>> messageList = new ArrayList<>();
            for (ChatMessage msg : newMessages) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", msg.id());
                m.put("type", msg.getTypeString());
                m.put("summary", msg.getSummaryOrContent(100));
                if (msg.file() != null) {
                    m.put("file", msg.file());
                }
                m.put("timestamp", msg.timestamp().toEpochMilli());
                messageList.add(m);
            }
            data.put("messages", messageList);
            data.put("lastMessageId", engine.getLastMessageId());

            // Include pending question if any
            if (pendingQuestion != null) {
                Map<String, Object> q = new LinkedHashMap<>();
                q.put("toolUseId", pendingQuestion.toolUseId());
                q.put("question", pendingQuestion.question());
                q.put("header", pendingQuestion.header());
                q.put("multiSelect", pendingQuestion.multiSelect());

                List<Map<String, String>> opts = new ArrayList<>();
                for (UserQuestion.Option opt : pendingQuestion.options()) {
                    Map<String, String> o = new LinkedHashMap<>();
                    o.put("label", opt.label());
                    o.put("description", opt.description());
                    opts.add(o);
                }
                q.put("options", opts);
                data.put("pendingQuestion", q);
            }

            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(data));

        } catch (Exception e) {
            log.error("Poll error: {}", e.getMessage(), e);
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }

    /**
     * POST /hr/answer
     * Body: {"answer": "selected option label"}
     *
     * Answer a pending question from AskUserQuestion tool.
     */
    public static void handleAnswer(HttpExchange exchange) throws IOException {
        if (!HttpHelpers.requireMethod(exchange, "POST")) return;

        try {
            JsonNode body = HttpHelpers.parseBody(exchange);

            String answer = body.has("answer") ? body.get("answer").asText() : null;
            if (answer == null || answer.isEmpty()) {
                HttpHelpers.sendResponse(exchange, 400,
                    HttpHelpers.errorResponse("answer is required"));
                return;
            }

            if (pendingQuestion == null) {
                HttpHelpers.sendResponse(exchange, 400,
                    HttpHelpers.errorResponse("No pending question"));
                return;
            }

            HeadlessRiderEngine engine = getOrCreateEngine();
            String toolUseId = pendingQuestion.toolUseId();
            pendingQuestion = null;  // Clear before answering

            engine.answerQuestion(toolUseId, List.of(answer));

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("answered", answer);
            data.put("state", engine.getState().name());

            HttpHelpers.sendResponse(exchange, 200, HttpHelpers.successResponse(data));
            log.info("HTTP API answered question: {}", answer);

        } catch (Exception e) {
            log.error("Answer error: {}", e.getMessage(), e);
            HttpHelpers.sendBadRequest(exchange, e);
        }
    }
}
