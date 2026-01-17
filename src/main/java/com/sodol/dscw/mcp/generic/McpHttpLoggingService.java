package com.sodol.dscw.mcp.generic;

import com.sun.net.httpserver.HttpExchange;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * HTTP logging and exchange listener notification service.
 * Handles request/response logging and listener callbacks.
 */
public class McpHttpLoggingService {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final String logName;
    private boolean enabled = true;
    private Logger httpFileLogger;
    private HttpExchangeListener listener;

    // Thread-local storage for request info (for exchange listener)
    private static final ThreadLocal<ExchangeContext> exchangeContext = new ThreadLocal<>();

    private static class ExchangeContext {
        long startTime;
        String method;
        String url;
        Map<String, String> requestHeaders;
        String requestBody;
    }

    public McpHttpLoggingService(String logName) {
        this.logName = logName;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setHttpFileLogger(Logger logger) {
        this.httpFileLogger = logger;
    }

    public void setListener(HttpExchangeListener listener) {
        this.listener = listener;
    }

    public void logRequest(HttpExchange ex, String body) {
        // Store context for exchange listener
        if (listener != null) {
            ExchangeContext ctx = new ExchangeContext();
            ctx.startTime = System.currentTimeMillis();
            ctx.method = ex.getRequestMethod();
            ctx.url = ex.getRequestURI().toString();
            ctx.requestHeaders = new LinkedHashMap<>();
            ex.getRequestHeaders().forEach((key, values) ->
                ctx.requestHeaders.put(key, String.join(", ", values)));
            ctx.requestBody = body;
            exchangeContext.set(ctx);
        }

        if (!enabled) return;
        StringBuilder sb = new StringBuilder();
        sb.append("\n========== HTTP REQUEST ==========\n");
        sb.append(ex.getRequestMethod()).append(" ").append(ex.getRequestURI()).append("\n");
        sb.append("Remote: ").append(ex.getRemoteAddress()).append("\n");
        sb.append("--- Headers ---\n");
        ex.getRequestHeaders().forEach((key, values) ->
            sb.append("  ").append(key).append(": ").append(String.join(", ", values)).append("\n"));
        if (body != null && !body.isEmpty()) {
            sb.append("--- Body ---\n");
            sb.append(formatJsonForLog(body)).append("\n");
        }
        sb.append("==================================");
        log.trace("{}", sb);
        if (httpFileLogger != null) {
            httpFileLogger.trace("{}", sb);
        }
    }

    public void logResponse(HttpExchange ex, int status, String body) {
        if (!enabled) return;
        StringBuilder sb = new StringBuilder();
        sb.append("\n========== HTTP RESPONSE ==========\n");
        sb.append("Status: ").append(status).append("\n");
        sb.append("--- Headers ---\n");
        ex.getResponseHeaders().forEach((key, values) ->
            sb.append("  ").append(key).append(": ").append(String.join(", ", values)).append("\n"));
        if (body != null && !body.isEmpty()) {
            sb.append("--- Body ---\n");
            sb.append(formatJsonForLog(body)).append("\n");
        }
        sb.append("===================================");
        log.trace("{}", sb);
        if (httpFileLogger != null) {
            httpFileLogger.trace("{}", sb);
        }
    }

    private String formatJsonForLog(String json) {
        if (json == null) return "";
        try {
            Object obj = McpServerStandalone.JSON.readValue(json, Object.class);
            return McpServerStandalone.JSON.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        } catch (Exception e) {
            return json;
        }
    }

    /**
     * Notify the HTTP exchange listener with complete request/response data.
     */
    public void notifyListener(HttpExchange ex, int status, String statusText, String responseBody) {
        if (listener == null) return;

        ExchangeContext ctx = exchangeContext.get();
        if (ctx == null) return;

        try {
            // Collect response headers
            Map<String, String> responseHeaders = new LinkedHashMap<>();
            ex.getResponseHeaders().forEach((key, values) ->
                responseHeaders.put(key, String.join(", ", values)));

            long duration = System.currentTimeMillis() - ctx.startTime;

            listener.onExchange(
                ctx.startTime,
                ctx.method,
                ctx.url,
                ctx.requestHeaders,
                ctx.requestBody,
                status,
                statusText,
                responseHeaders,
                responseBody,
                duration
            );
        } finally {
            exchangeContext.remove();
        }
    }
}
