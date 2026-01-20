package com.sodol.dscw.debug_api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;

/**
 * HTTP request/response helpers for Debug API.
 * Provides JSON serialization, response building, and request parsing.
 */
public class HttpHelpers {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    // Jackson mapper for JSON serialization
    public static final ObjectMapper mapper = new ObjectMapper();

    /**
     * Send HTTP response.
     */
    public static void sendResponse(HttpExchange exchange, int code, String body) throws IOException {
        log.trace("Response [{}]: {}", code, body);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    /**
     * Build success response.
     */
    public static String successResponse(Object data) {
        try {
            String time = java.time.LocalTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss.SSS"));
            ObjectNode root = mapper.createObjectNode();
            root.put("success", true);
            root.put("time", time);
            root.set("data", mapper.valueToTree(data));
            return mapper.writeValueAsString(root);
        } catch (Exception e) {
            return "{\"success\":false,\"error\":\"Failed to serialize response\"}";
        }
    }

    /**
     * Build error response.
     */
    public static String errorResponse(String message) {
        try {
            String time = java.time.LocalTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss.SSS"));
            ObjectNode root = mapper.createObjectNode();
            root.put("success", false);
            root.put("time", time);
            root.put("error", message);
            return mapper.writeValueAsString(root);
        } catch (Exception e) {
            return "{\"success\":false,\"error\":\"" + message.replace("\"", "'") + "\"}";
        }
    }

    /**
     * Send 400 bad request with exception message.
     */
    public static void sendBadRequest(HttpExchange exchange, Exception e) throws IOException {
        sendResponse(exchange, 400, errorResponse("Invalid request: " + e.getMessage()));
    }

    /**
     * Log request at trace level.
     */
    public static void logRequest(HttpExchange exchange) {
        log.trace("Request: {} {}", exchange.getRequestMethod(), exchange.getRequestURI());
    }

    /**
     * Check HTTP method and send 405 if wrong.
     * @return true if method matches, false if error sent
     */
    public static boolean requireMethod(HttpExchange exchange, String method) throws IOException {
        logRequest(exchange);
        if (!exchange.getRequestMethod().equals(method)) {
            sendResponse(exchange, 405, errorResponse("Method not allowed"));
            return false;
        }
        return true;
    }

    /**
     * Read request body.
     */
    public static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            String body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            if (!body.isEmpty()) {
                log.trace("Request body: {}", body);
            }
            return body;
        }
    }

    /**
     * Read and parse JSON body.
     */
    public static JsonNode parseBody(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        return mapper.readTree(body);
    }
}
