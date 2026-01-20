package com.sodol.dscw.mcp.generic;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

/**
 * Stdio-to-HTTP relay for MCP (Streamable HTTP transport).
 *
 * <p>Reads JSON-RPC from stdin, forwards to remote MCP server via HTTP POST,
 * returns response to stdout. Pure relay with no local tool execution.</p>
 *
 * <p>All HTTP errors result in a friendly error response to the client.
 * The stdio loop continues regardless of HTTP failures.</p>
 *
 * <h2>Usage</h2>
 * <pre>
 * java -cp "lib/*;out" com.sodol.dscw.mcp.generic.McpStdioRelay --wd &lt;path&gt; --url &lt;url&gt;
 * </pre>
 *
 * <h2>Arguments</h2>
 * <ul>
 *   <li>{@code --wd PATH} — Working directory for logging (required)</li>
 *   <li>{@code --url URL} — Remote MCP server URL (required)</li>
 * </ul>
 */
public class McpStdioRelay {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private final String remoteUrl;
    private final HttpClient httpClient;

    public McpStdioRelay(String remoteUrl) {
        this.remoteUrl = remoteUrl;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    }

    /**
     * Run the stdio message loop.
     * Reads JSON-RPC from stdin, forwards to remote server, writes response to stdout.
     * Loop continues until stdin is closed.
     */
    public void run() {
        log.info("Starting stdio message loop, forwarding to {}", remoteUrl);
        try {
            BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.trim().isEmpty()) continue;

                log.trace("Request: {}", line);
                String response = forward(line);
                if (response != null) {
                    log.trace("Response: {}", response);
                    System.out.println(response);
                    System.out.flush();
                }
            }
        } catch (Exception e) {
            log.error("Stdio error: {}", e.getMessage(), e);
        }
        log.info("Stdio message loop ended");
    }

    /**
     * Forward a JSON-RPC request to the remote server.
     *
     * @param body Raw JSON-RPC request
     * @return JSON-RPC response, or null for notifications (202) or errors on notifications
     */
    private String forward(String body) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(remoteUrl))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .timeout(Duration.ofSeconds(30))
                .build();

            log.debug("POST {} ({} bytes)", remoteUrl, body.length());
            HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());
            log.debug("Response status: {}", response.statusCode());

            // 202 = notification, no response to stdout
            if (response.statusCode() == 202) {
                return null;
            }
            // 200 = success, return body
            if (response.statusCode() == 200) {
                return response.body();
            }
            // Other status = error
            log.warn("Unexpected status {}: {}", response.statusCode(), response.body());
            return errorResponse(body);

        } catch (Exception e) {
            log.debug("Forward failed: {}", e.getMessage());
            return errorResponse(body);
        }
    }

    /**
     * Build a JSON-RPC error response for the given request.
     *
     * @param requestBody Original request (to extract id)
     * @return JSON-RPC error response, or null if request was a notification
     */
    private String errorResponse(String requestBody) {
        try {
            JsonNode request = JSON.readTree(requestBody);
            JsonNode id = request.get("id");
            if (id == null) return null;  // Notification - no error response

            Map<String, Object> response = Map.of(
                "jsonrpc", "2.0",
                "id", id.isNumber() ? id.asInt() : id.asText(),
                "error", Map.of(
                    "code", -32000,
                    "message", "I am on a coffee break, come back later"
                )
            );
            return JSON.writeValueAsString(response);
        } catch (Exception e) {
            log.error("Failed to build error response: {}", e.getMessage());
            return null;
        }
    }

    public static void main(String[] args) {
        String workingDirectory = null;
        String url = null;

        // Parse args
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--wd" -> {
                    if (i + 1 < args.length) workingDirectory = args[++i];
                }
                case "--url" -> {
                    if (i + 1 < args.length) url = args[++i];
                }
            }
        }

        // Validate
        if (workingDirectory == null) {
            System.err.println("Error: --wd <path> is required");
            System.err.println("Usage: McpStdioRelay --wd <path> --url <url>");
            System.exit(1);
        }
        if (url == null) {
            System.err.println("Error: --url <url> is required");
            System.err.println("Usage: McpStdioRelay --wd <path> --url <url>");
            System.exit(1);
        }

        // Initialize logging (in-memory first, then file - prevents stdout pollution)
        AppLogger.initializeInMemoryOnly();
        AppLogger.initialize(Path.of(workingDirectory), McpStdioRelay.class);
        AppLogger.flushEarlyLogs();

        log.info("PID: {}", ProcessHandle.current().pid());
        log.info("McpStdioRelay starting");
        log.info("  Remote URL: {}", url);
        log.info("Startup complete");

        new McpStdioRelay(url).run();
    }
}
