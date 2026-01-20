package com.sodol.dscw.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.generic.*;
import com.sodol.dscw.mcp.tools.EchoTool;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.dscw.mcp.tools.file_tools.ListDirTool;
import com.sodol.infra.AppLogger;
import com.sodol.infra.SandboxRegistryVirtual;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * MCP Infrastructure Integration Test CLI.
 *
 * Tests proxy/backend infrastructure with FULL OAuth authentication:
 * - Backend registration and routing
 * - Multi-context backends
 * - Backend lifecycle (stop, restart, re-register)
 * - Health check status transitions
 * - Tool configuration changes on re-registration
 * - File transfer (download/upload URLs)
 * - Error paths
 *
 * Architecture:
 * - Proxy on port 8080
 * - Client requests via https://sodol.org/{backend}/mcp (with OAuth)
 * - Backends register with http://localhost:8080
 */
public class Run_MCP_IntegrationTest_CLI {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");
    private static final Path TEST_DIR = WORKING_DIR.resolve("data_runtime/mcp_test");

    private static final int PROXY_PORT = 8080;
    private static final int ALPHA_PORT = 8081;
    private static final int GAMMA_PORT = 8083;
    private static final String REGISTRATION_SECRET = "test-secret";

    private static final String EXTERNAL_URL = "https://sodol.org";
    private static final String PROXY_LOCAL_URL = "http://localhost:" + PROXY_PORT;

    // OAuth credentials
    private static final String CLIENT_ID = "ds";
    private static final String CLIENT_SECRET = "sdfhgdgfhdf";

    private McpServerProxy proxy;
    private McpServerBackend backendAlpha;
    private McpServerBackend backendGamma;
    private HttpClient http;

    // OAuth token (obtained at setup)
    private String accessToken;

    private final AtomicInteger passed = new AtomicInteger(0);
    private final AtomicInteger failed = new AtomicInteger(0);

    public static void main(String[] args) {
        AppLogger.initializeWithConsole(WORKING_DIR, Run_MCP_IntegrationTest_CLI.class, Level.DEBUG);
        new Run_MCP_IntegrationTest_CLI().run();
    }

    void run() {
        log.info("=== MCP Infrastructure Integration Test ===");
        log.info("Client URL: {}", EXTERNAL_URL);
        log.info("Backend registration: {}", PROXY_LOCAL_URL);
        log.info("");

        try {
            setup();
            runAllTests();
        } catch (Exception e) {
            log.error("Test suite failed with exception", e);
            failed.incrementAndGet();
        } finally {
            cleanup();
        }

        printSummary();
    }

    // =========================================================================
    // Setup
    // =========================================================================

    void setup() throws Exception {
        log.info("Setting up test environment...");

        http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)  // Handle redirects manually for OAuth
            .build();

        createTestFiles();
        startProxy();
        obtainOAuthToken();

        log.info("Setup complete");
        log.info("");
    }

    void createTestFiles() throws IOException {
        log.info("  Creating test files in {}", TEST_DIR);

        if (Files.exists(TEST_DIR)) {
            deleteRecursively(TEST_DIR);
        }

        // Alpha backend files
        Path alphaDir = TEST_DIR.resolve("alpha");
        Files.createDirectories(alphaDir.resolve("subdir"));
        Files.writeString(alphaDir.resolve("file1.txt"), "Content of file1 from alpha");
        Files.writeString(alphaDir.resolve("subdir/file2.txt"), "Content of file2 in subdir");

        // Gamma backend files (multi-context)
        Path gammaDir = TEST_DIR.resolve("gamma");
        Files.createDirectories(gammaDir.resolve("public"));
        Files.createDirectories(gammaDir.resolve("admin"));
        Files.writeString(gammaDir.resolve("public/readme.txt"), "Public readme content");
        Files.writeString(gammaDir.resolve("admin/config.txt"), "Admin config content");

        log.info("  Created test files");
    }

    void startProxy() throws IOException {
        log.info("  Starting proxy on port {}", PROXY_PORT);

        McpProxySettings settings = new McpProxySettings() {
            @Override public int getMcpPort() { return PROXY_PORT; }
            @Override public String getRegistrationSecret() { return REGISTRATION_SECRET; }
            @Override public boolean isAuthEnabled() { return true; }
            @Override public String getExternalUrl() { return EXTERNAL_URL; }
            @Override public String getAuthClientId() { return CLIENT_ID; }
            @Override public String getAuthClientSecret() { return CLIENT_SECRET; }
        };

        proxy = new McpServerProxy(settings, "TestProxy", "1.0", null, null);
        proxy.start();

        log.info("  Proxy started");
    }

    /**
     * Obtain OAuth access token via PKCE flow.
     */
    void obtainOAuthToken() throws Exception {
        log.info("  Obtaining OAuth token via PKCE...");

        // Generate code verifier and challenge
        byte[] verifierBytes = new byte[32];
        new SecureRandom().nextBytes(verifierBytes);
        String codeVerifier = Base64.getUrlEncoder().withoutPadding().encodeToString(verifierBytes);

        byte[] challengeHash = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
        String codeChallenge = Base64.getUrlEncoder().withoutPadding().encodeToString(challengeHash);

        // Step 1: Authorization request
        String redirectUri = "http://localhost:9999/callback";
        String authUrl = EXTERNAL_URL + "/authorize?" +
            "client_id=" + URLEncoder.encode(CLIENT_ID, StandardCharsets.UTF_8) +
            "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8) +
            "&response_type=code" +
            "&code_challenge=" + URLEncoder.encode(codeChallenge, StandardCharsets.UTF_8) +
            "&code_challenge_method=S256" +
            "&state=test";

        HttpRequest authReq = HttpRequest.newBuilder()
            .uri(URI.create(authUrl))
            .GET()
            .timeout(Duration.ofSeconds(10))
            .build();

        HttpResponse<String> authResp = http.send(authReq, HttpResponse.BodyHandlers.ofString());

        if (authResp.statusCode() != 302) {
            throw new RuntimeException("OAuth authorize failed: " + authResp.statusCode() + " " + authResp.body());
        }

        // Extract code from redirect location
        String location = authResp.headers().firstValue("Location").orElseThrow();
        String code = extractQueryParam(location, "code");

        // Step 2: Token request
        String tokenBody = "grant_type=authorization_code" +
            "&client_id=" + URLEncoder.encode(CLIENT_ID, StandardCharsets.UTF_8) +
            "&client_secret=" + URLEncoder.encode(CLIENT_SECRET, StandardCharsets.UTF_8) +
            "&code=" + URLEncoder.encode(code, StandardCharsets.UTF_8) +
            "&code_verifier=" + URLEncoder.encode(codeVerifier, StandardCharsets.UTF_8) +
            "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8);

        HttpRequest tokenReq = HttpRequest.newBuilder()
            .uri(URI.create(EXTERNAL_URL + "/token"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(tokenBody))
            .timeout(Duration.ofSeconds(10))
            .build();

        HttpResponse<String> tokenResp = http.send(tokenReq, HttpResponse.BodyHandlers.ofString());

        if (tokenResp.statusCode() != 200) {
            throw new RuntimeException("OAuth token failed: " + tokenResp.statusCode() + " " + tokenResp.body());
        }

        JsonNode tokenJson = JSON.readTree(tokenResp.body());
        accessToken = tokenJson.get("access_token").asText();

        log.info("  OAuth token obtained");
    }

    String extractQueryParam(String url, String param) {
        int idx = url.indexOf(param + "=");
        if (idx == -1) throw new RuntimeException("Missing " + param + " in: " + url);
        int start = idx + param.length() + 1;
        int end = url.indexOf('&', start);
        if (end == -1) end = url.length();
        return url.substring(start, end);
    }

    // =========================================================================
    // Test Runner
    // =========================================================================

    void runAllTests() throws Exception {
        part1_BasicRouting();
        part2_MultiContext();
        part3_BackendLifecycle();
        part4_HealthChecks();
        part5_ToolConfigChanges();
        part6_FileTransfer();
        part7_ErrorPaths();
    }

    // =========================================================================
    // Part 1: Basic Routing
    // =========================================================================

    void part1_BasicRouting() throws Exception {
        log.info("=== Part 1: Basic Routing ===");

        backendAlpha = createBackendWithListDir(ALPHA_PORT, "alpha", TEST_DIR.resolve("alpha"));
        waitForBackend("alpha");

        test("basic routing - list_dir via external URL with OAuth", () -> {
            String result = callTool("alpha", "list_dir", Map.of("path", "/"));
            assertContains(result, "alpha/", "Expected 'alpha/' in roots");
        });

        log.info("");
    }

    // =========================================================================
    // Part 2: Multi-Context Backend
    // =========================================================================

    void part2_MultiContext() throws Exception {
        log.info("=== Part 2: Multi-Context Backend ===");

        SandboxRegistryVirtual publicReg = new SandboxRegistryVirtual();
        publicReg.addRoot("public", TEST_DIR.resolve("gamma/public"));

        SandboxRegistryVirtual adminReg = new SandboxRegistryVirtual();
        adminReg.addRoot("admin", TEST_DIR.resolve("gamma/admin"));

        backendGamma = createMultiContextBackend(GAMMA_PORT, "gamma", publicReg, adminReg);
        waitForBackend("gamma");

        test("multi-context - default context", () -> {
            String result = callTool("gamma", "list_dir", Map.of("path", "/"));
            assertContains(result, "public/", "Default context should see 'public/' root");
        });

        test("multi-context - admin context", () -> {
            String result = callToolContext("gamma", "admin", "list_dir", Map.of("path", "/"));
            assertContains(result, "admin/", "Admin context should see 'admin/' root");
        });

        test("multi-context - isolation", () -> {
            String result = callToolContext("gamma", "admin", "list_dir", Map.of("path", "/"));
            assertNotContains(result, "public/", "Admin context should NOT see 'public/'");
        });

        backendGamma.stop();
        backendGamma = null;
        log.info("  Stopped gamma backend");

        log.info("");
    }

    // =========================================================================
    // Part 3: Backend Lifecycle
    // =========================================================================

    void part3_BackendLifecycle() throws Exception {
        log.info("=== Part 3: Backend Lifecycle ===");

        test("lifecycle - call to running backend", () -> {
            String result = callTool("alpha", "list_dir", Map.of("path", "/"));
            assertContains(result, "alpha/", "Should work while backend is running");
        });

        log.info("  Stopping alpha backend...");
        backendAlpha.stop();
        Thread.sleep(500);

        test("lifecycle - call to stopped backend returns error", () -> {
            String result = callTool("alpha", "list_dir", Map.of("path", "/"));
            assertContains(result, "coffee break", "Should return error when backend is down");
        });

        log.info("  Restarting alpha backend...");
        backendAlpha = createBackendWithListDir(ALPHA_PORT, "alpha", TEST_DIR.resolve("alpha"));
        Thread.sleep(2000);

        test("lifecycle - call works after restart", () -> {
            String result = callTool("alpha", "list_dir", Map.of("path", "/"));
            assertContains(result, "alpha/", "Should work after backend restarts");
        });

        log.info("");
    }

    // =========================================================================
    // Part 4: Health Checks
    // =========================================================================

    void part4_HealthChecks() throws Exception {
        log.info("=== Part 4: Health Check Transitions ===");

        test("health - initial state is HEALTHY", () -> {
            String status = proxy.getBackendHealth().get("alpha");
            assertEquals(status, "HEALTHY", "Alpha should be HEALTHY initially");
        });

        log.info("  Stopping alpha backend...");
        backendAlpha.stop();
        backendAlpha = null;

        log.info("  Waiting 35 seconds for health check cycle...");
        Thread.sleep(35_000);

        test("health - transitions to UNHEALTHY", () -> {
            String status = proxy.getBackendHealth().get("alpha");
            assertEquals(status, "UNHEALTHY", "Alpha should be UNHEALTHY after stopping");
        });

        log.info("  Restarting alpha backend...");
        backendAlpha = createBackendWithListDir(ALPHA_PORT, "alpha", TEST_DIR.resolve("alpha"));
        Thread.sleep(2000);

        test("health - HEALTHY after re-registration", () -> {
            String status = proxy.getBackendHealth().get("alpha");
            assertEquals(status, "HEALTHY", "Alpha should be HEALTHY after re-registration");
        });

        log.info("");
    }

    // =========================================================================
    // Part 5: Tool Configuration Changes
    // =========================================================================

    void part5_ToolConfigChanges() throws Exception {
        log.info("=== Part 5: Tool Configuration Changes ===");

        test("config - list_dir works initially", () -> {
            String result = callTool("alpha", "list_dir", Map.of("path", "/"));
            assertContains(result, "alpha/", "list_dir should work");
        });

        log.info("  Restarting alpha with echo tool instead of list_dir...");
        backendAlpha.stop();
        Thread.sleep(500);

        backendAlpha = createBackendWithEcho(ALPHA_PORT, "alpha");
        Thread.sleep(2000);

        test("config - echo works after reconfiguration", () -> {
            String result = callTool("alpha", "echo", Map.of("message", "hello"));
            assertContains(result, "hello", "echo should return message");
        });

        test("config - list_dir fails after removal", () -> {
            String result = callTool("alpha", "list_dir", Map.of("path", "/"));
            assertContains(result, "Unknown tool", "Should report unknown tool");
        });

        log.info("  Restoring alpha with list_dir and file transfer...");
        backendAlpha.stop();
        Thread.sleep(500);
        backendAlpha = createBackendWithFileTransfer(ALPHA_PORT, "alpha", TEST_DIR.resolve("alpha"));
        Thread.sleep(2000);

        log.info("");
    }

    // =========================================================================
    // Part 6: File Transfer
    // =========================================================================

    void part6_FileTransfer() throws Exception {
        log.info("=== Part 6: File Transfer ===");

        // Test download URL generation
        test("file transfer - get_file_download_url returns external URL", () -> {
            String result = callTool("alpha", "get_file_download_url", Map.of("path", "/alpha/file1.txt"));
            assertContains(result, EXTERNAL_URL, "Download URL should use external URL");
            assertContains(result, "/file/download/", "Should contain download path");
        });

        // Test actual download (no auth needed for file endpoints with token)
        test("file transfer - download works", () -> {
            String urlResult = callTool("alpha", "get_file_download_url", Map.of("path", "/alpha/file1.txt"));
            String downloadUrl = extractUrl(urlResult);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(downloadUrl))
                .GET()
                .timeout(Duration.ofSeconds(10))
                .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp.statusCode()), "200", "Download should succeed");
            assertContains(resp.body(), "Content of file1", "Downloaded content should match");
        });

        // Test upload URL generation
        test("file transfer - get_file_upload_url returns external URL", () -> {
            String result = callTool("alpha", "get_file_upload_url", Map.of("path", "/alpha/uploaded.txt"));
            assertContains(result, EXTERNAL_URL, "Upload URL should use external URL");
            assertContains(result, "/file/upload/", "Should contain upload path");
        });

        // Test actual upload
        test("file transfer - upload works", () -> {
            String urlResult = callTool("alpha", "get_file_upload_url", Map.of("path", "/alpha/uploaded.txt"));
            String uploadUrl = extractUrl(urlResult);

            String uploadContent = "This is uploaded content";
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(uploadUrl))
                .POST(HttpRequest.BodyPublishers.ofString(uploadContent))
                .timeout(Duration.ofSeconds(10))
                .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp.statusCode()), "200", "Upload should succeed");

            // Verify file exists
            Path uploadedFile = TEST_DIR.resolve("alpha/uploaded.txt");
            assertTrue(Files.exists(uploadedFile), "Uploaded file should exist");
            String content = Files.readString(uploadedFile);
            assertEquals(content, uploadContent, "Uploaded content should match");
        });

        // Test token is one-time use
        test("file transfer - token is one-time use", () -> {
            String urlResult = callTool("alpha", "get_file_download_url", Map.of("path", "/alpha/file1.txt"));
            String downloadUrl = extractUrl(urlResult);

            // First request succeeds
            HttpRequest req1 = HttpRequest.newBuilder()
                .uri(URI.create(downloadUrl))
                .GET()
                .timeout(Duration.ofSeconds(10))
                .build();
            HttpResponse<String> resp1 = http.send(req1, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp1.statusCode()), "200", "First download should succeed");

            // Second request with same token fails
            HttpRequest req2 = HttpRequest.newBuilder()
                .uri(URI.create(downloadUrl))
                .GET()
                .timeout(Duration.ofSeconds(10))
                .build();
            HttpResponse<String> resp2 = http.send(req2, HttpResponse.BodyHandlers.ofString());
            assertTrue(resp2.statusCode() == 404 || resp2.statusCode() == 410,
                "Second download should fail (token consumed)");
        });

        log.info("");
    }

    // =========================================================================
    // Part 7: Error Paths
    // =========================================================================

    void part7_ErrorPaths() throws Exception {
        log.info("=== Part 7: Error Paths ===");

        test("error - non-existent backend", () -> {
            try {
                callTool("nonexistent", "list_dir", Map.of("path", "/"));
                throw new AssertionError("Should fail for non-existent backend");
            } catch (Exception e) {
                log.debug("    Expected error: {}", e.getMessage());
            }
        });

        test("error - unknown tool", () -> {
            String result = callTool("alpha", "unknown_tool", Map.of("path", "/"));
            assertContains(result, "Unknown tool", "Should report unknown tool");
        });

        log.info("");
    }

    // =========================================================================
    // Backend Factory Methods
    // =========================================================================

    McpServerBackend createBackendWithListDir(int port, String name, Path sandboxPath) throws IOException {
        SandboxRegistryVirtual registry = new SandboxRegistryVirtual();
        registry.addRoot(name, sandboxPath);

        McpBackendSettings settings = backendSettings(port, name);
        McpServerBackend backend = new McpServerBackend(settings, name, "1.0");

        var ctx = backend.getOrCreateContext("");
        ctx.addTool(() -> new ListDirTool(registry, false, null), listDirSchema());

        backend.start();
        return backend;
    }

    McpServerBackend createBackendWithEcho(int port, String name) throws IOException {
        McpBackendSettings settings = backendSettings(port, name);
        McpServerBackend backend = new McpServerBackend(settings, name, "1.0");

        var ctx = backend.getOrCreateContext("");
        ctx.addTool(EchoTool::new, echoSchema());

        backend.start();
        return backend;
    }

    McpServerBackend createBackendWithFileTransfer(int port, String name, Path sandboxPath) throws IOException {
        SandboxRegistryVirtual registry = new SandboxRegistryVirtual();
        registry.addRoot(name, sandboxPath);

        McpBackendSettings settings = backendSettings(port, name);
        McpServerBackend backend = new McpServerBackend(settings, name, "1.0");

        var ctx = backend.getOrCreateContext("");
        ctx.addTool(() -> new ListDirTool(registry, false, null), listDirSchema());

        // Enable file transfer with sandbox validation
        FilePathValidator validator = (virtualPath, forUpload) -> registry.resolve(virtualPath);
        backend.enableFileTransfer("", validator, null);

        backend.start();
        return backend;
    }

    McpServerBackend createMultiContextBackend(int port, String name,
                                               SandboxRegistryVirtual publicReg,
                                               SandboxRegistryVirtual adminReg) throws IOException {
        McpBackendSettings settings = backendSettings(port, name);
        McpServerBackend backend = new McpServerBackend(settings, name, "1.0");

        var defaultCtx = backend.getOrCreateContext("");
        defaultCtx.addTool(() -> new ListDirTool(publicReg, false, null), listDirSchema());

        var adminCtx = backend.getOrCreateContext("admin");
        adminCtx.addTool(() -> new ListDirTool(adminReg, false, null), listDirSchema());

        backend.start();
        return backend;
    }

    McpBackendSettings backendSettings(int port, String name) {
        return new McpBackendSettings() {
            @Override public int getMcpPort() { return port; }
            @Override public String getProxyUrl() { return PROXY_LOCAL_URL; }
            @Override public String getBackendName() { return name; }
            @Override public String getProxySecret() { return REGISTRATION_SECRET; }
        };
    }

    void waitForBackend(String name) throws InterruptedException {
        log.info("  Waiting for '{}' registration...", name);
        for (int i = 0; i < 50; i++) {
            if (proxy.getBackendHealth().containsKey(name)) {
                log.info("  Backend '{}' registered", name);
                return;
            }
            Thread.sleep(100);
        }
        throw new RuntimeException("Backend '" + name + "' failed to register");
    }

    // =========================================================================
    // HTTP Helpers
    // =========================================================================

    String callTool(String backend, String toolName, Map<String, Object> args) throws Exception {
        return callToolContext(backend, "", toolName, args);
    }

    String callToolContext(String backend, String context, String toolName,
                           Map<String, Object> args) throws Exception {
        String path = context.isEmpty()
            ? "/" + backend + "/mcp"
            : "/" + backend + "/" + context + "/mcp";
        String url = EXTERNAL_URL + path;

        ObjectNode request = JSON.createObjectNode();
        request.put("jsonrpc", "2.0");
        request.put("method", "tools/call");
        request.put("id", 1);

        ObjectNode params = request.putObject("params");
        params.put("name", toolName);
        ObjectNode arguments = params.putObject("arguments");
        for (var entry : args.entrySet()) {
            if (entry.getValue() instanceof Boolean) {
                arguments.put(entry.getKey(), (Boolean) entry.getValue());
            } else {
                arguments.put(entry.getKey(), entry.getValue().toString());
            }
        }

        String body = JSON.writeValueAsString(request);

        HttpRequest httpReq = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + accessToken)
            .timeout(Duration.ofSeconds(10))
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();

        HttpResponse<String> resp = http.send(httpReq, HttpResponse.BodyHandlers.ofString());

        if (resp.statusCode() != 200) {
            throw new RuntimeException("HTTP " + resp.statusCode() + ": " + resp.body());
        }

        JsonNode json = JSON.readTree(resp.body());

        if (json.has("error")) {
            throw new RuntimeException("MCP error: " + json.get("error"));
        }

        JsonNode result = json.path("result");
        JsonNode content = result.path("content");
        if (content.isArray() && content.size() > 0) {
            return content.get(0).path("text").asText();
        }

        return result.toString();
    }

    String extractUrl(String text) {
        // Extract URL from tool result text
        int httpsIdx = text.indexOf("https://");
        if (httpsIdx == -1) {
            throw new RuntimeException("No URL found in: " + text);
        }
        int endIdx = text.indexOf('\n', httpsIdx);
        if (endIdx == -1) endIdx = text.length();
        return text.substring(httpsIdx, endIdx).trim();
    }

    // =========================================================================
    // Tool Schemas
    // =========================================================================

    ToolSchema listDirSchema() {
        ObjectNode props = JSON.createObjectNode();
        props.putObject("path").put("type", "string");
        props.putObject("recursive").put("type", "boolean");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("list_dir", "List directory contents", inputSchema);
    }

    ToolSchema echoSchema() {
        ObjectNode props = JSON.createObjectNode();
        props.putObject("message").put("type", "string");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("message");

        return new ToolSchema("echo", "Echo a message", inputSchema);
    }

    // =========================================================================
    // Test Framework
    // =========================================================================

    void test(String name, TestAction action) {
        try {
            action.run();
            pass(name);
        } catch (AssertionError e) {
            fail(name, e.getMessage());
        } catch (Exception e) {
            fail(name, "Exception: " + e.getMessage());
        }
    }

    @FunctionalInterface
    interface TestAction {
        void run() throws Exception;
    }

    void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    void assertEquals(String actual, String expected, String message) {
        if (actual == null || !actual.equals(expected)) {
            throw new AssertionError(message + " (expected: " + expected + ", actual: " + actual + ")");
        }
    }

    void assertContains(String text, String substring, String message) {
        if (text == null || !text.contains(substring)) {
            throw new AssertionError(message + " (text: " + text + ")");
        }
    }

    void assertNotContains(String text, String substring, String message) {
        if (text != null && text.contains(substring)) {
            throw new AssertionError(message + " (text: " + text + ")");
        }
    }

    void pass(String test) {
        passed.incrementAndGet();
        log.info("  \u2713 PASS: {}", test);
    }

    void fail(String test, String reason) {
        failed.incrementAndGet();
        log.error("  \u2717 FAIL: {} - {}", test, reason);
    }

    // =========================================================================
    // Cleanup
    // =========================================================================

    void cleanup() {
        log.info("=== Cleanup ===");

        if (backendAlpha != null) {
            backendAlpha.stop();
            log.info("  Stopped backend alpha");
        }

        if (backendGamma != null) {
            backendGamma.stop();
            log.info("  Stopped backend gamma");
        }

        if (proxy != null) {
            proxy.stop();
            log.info("  Stopped proxy");
        }

        try {
            if (Files.exists(TEST_DIR)) {
                deleteRecursively(TEST_DIR);
                log.info("  Deleted test files");
            }
        } catch (IOException e) {
            log.warn("  Failed to delete test files: {}", e.getMessage());
        }
    }

    void deleteRecursively(Path path) throws IOException {
        Files.walk(path)
            .sorted(Comparator.reverseOrder())
            .forEach(p -> {
                try {
                    Files.delete(p);
                } catch (IOException e) {
                    log.warn("Failed to delete: {}", p);
                }
            });
    }

    void printSummary() {
        log.info("");
        log.info("=== Results: {} passed, {} failed ===", passed.get(), failed.get());

        if (failed.get() > 0) {
            System.exit(1);
        }
    }
}
