package com.sodol.dscw.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.dscw.mcp.generic.*;
import com.sodol.dscw.mcp.tools.ToolSchema;
import com.sodol.dscw.mcp.tools.file_tools.ListDirTool;
import com.sodol.infra.AppLogger;
import com.sodol.infra.SandboxRegistry;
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
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * File Transfer HEAD/GET Test CLI.
 *
 * Tests HEAD-then-GET file download pattern through Mayak proxy:
 * 1. Starts local proxy on port 8080
 * 2. Starts backend with file transfer enabled
 * 3. Client makes requests through sodol.org (Cloudflare → local proxy)
 * 4. Tests HEAD → GET flow with same token
 * 5. Tests error cases
 *
 * Architecture:
 *   CLI → https://sodol.org → Cloudflare → localhost:8080 (proxy) → localhost:8081 (backend)
 */
public class Run_FileTransfer_Test_CLI {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");

    // Ports
    private static final int PROXY_PORT = 8080;
    private static final int BACKEND_PORT = 8081;
    private static final String REGISTRATION_SECRET = "test-secret";

    // URLs
    private static final String EXTERNAL_URL = "https://sodol.org";
    private static final String PROXY_LOCAL_URL = "http://localhost:" + PROXY_PORT;

    // OAuth credentials
    private static final String CLIENT_ID = "ds";
    private static final String CLIENT_SECRET = "sdfhgdgfhdf";

    // Backend name (for proxy routing)
    private static final String BACKEND_NAME = "filetest";

    // Test file (virtual path - no alias prefix, just relative to sandbox root)
    private static final String TEST_FILE_PATH = "/CLAUDE.md";

    private McpServerProxy proxy;
    private McpServerBackend backend;
    private HttpClient http;
    private String accessToken;

    private final AtomicInteger passed = new AtomicInteger(0);
    private final AtomicInteger failed = new AtomicInteger(0);

    public static void main(String[] args) {
        AppLogger.initializeWithConsole(WORKING_DIR, Run_FileTransfer_Test_CLI.class, Level.DEBUG);
        new Run_FileTransfer_Test_CLI().run();
    }

    void run() {
        log.info("=== File Transfer HEAD/GET Test ===");
        log.info("External URL: {}", EXTERNAL_URL);
        log.info("Local proxy: {}", PROXY_LOCAL_URL);
        log.info("Backend name: {}", BACKEND_NAME);
        log.info("Test file: {}", TEST_FILE_PATH);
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
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

        startProxy();
        startBackend();
        obtainOAuthToken();

        log.info("Setup complete");
        log.info("");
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

    void startBackend() throws Exception {
        log.info("  Starting backend on port {} with sandbox...", BACKEND_PORT);

        // Create sandbox with project root
        SandboxRegistryVirtual registry = new SandboxRegistryVirtual();
        registry.addRoot("dscw", WORKING_DIR);

        McpBackendSettings settings = new McpBackendSettings() {
            @Override public int getMcpPort() { return BACKEND_PORT; }
            @Override public String getProxyUrl() { return PROXY_LOCAL_URL; }
            @Override public String getBackendName() { return BACKEND_NAME; }
            @Override public String getProxySecret() { return REGISTRATION_SECRET; }
        };

        backend = new McpServerBackend(settings, BACKEND_NAME, "1.0");

        var ctx = backend.getOrCreateContext("");
        ctx.addTool(() -> new ListDirTool(registry, false, null), listDirSchema(registry));

        // Enable file transfer with sandbox validation
        FilePathValidator validator = (virtualPath, forUpload) -> registry.resolve(virtualPath);
        backend.enableFileTransfer("", validator, null);

        backend.start();

        // Wait for registration
        waitForBackend(BACKEND_NAME);

        log.info("  Backend started and registered");
    }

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

    void waitForBackend(String name) throws InterruptedException {
        log.info("  Waiting for '{}' registration...", name);
        for (int i = 0; i < 50; i++) {
            if (proxy.getBackendHealth().containsKey(name)) {
                log.info("  Backend '{}' registered", name);
                return;
            }
            Thread.sleep(100);
        }
        throw new RuntimeException("Backend '" + name + "' did not register within timeout");
    }

    // =========================================================================
    // Test Runner
    // =========================================================================

    void runAllTests() throws Exception {
        testHeadThenGet();
        testTokenConsumedAfterGet();
        testHeadPreservesToken();
        testInvalidToken();
        testWrongPath();
        testNonExistentFile();
    }

    // =========================================================================
    // Tests
    // =========================================================================

    void testHeadThenGet() throws Exception {
        log.info("=== Test: HEAD then GET with same token ===");

        // Get download URL
        String downloadUrl = getDownloadUrl(TEST_FILE_PATH);
        log.info("  Download URL: {}", downloadUrl);

        // HEAD request
        test("HEAD returns 200 with Content-Length", () -> {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(downloadUrl))
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(10))
                .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp.statusCode()), "200", "HEAD should return 200");

            String contentLength = resp.headers().firstValue("Content-Length").orElse(null);
            assertNotNull(contentLength, "HEAD should return Content-Length header");
            log.info("    Content-Length: {}", contentLength);

            // HEAD should have empty body
            assertTrue(resp.body().isEmpty(), "HEAD body should be empty");
        });

        // GET request with same token
        test("GET returns 200 with file content", () -> {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(downloadUrl))
                .GET()
                .timeout(Duration.ofSeconds(10))
                .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp.statusCode()), "200", "GET should return 200");

            // Verify content contains expected text
            assertContains(resp.body(), "CLAUDE.md", "Body should contain CLAUDE.md content");
            log.info("    Downloaded {} bytes", resp.body().length());
        });

        log.info("");
    }

    void testTokenConsumedAfterGet() throws Exception {
        log.info("=== Test: Token consumed after GET ===");

        String downloadUrl = getDownloadUrl(TEST_FILE_PATH);

        // GET to consume the token
        HttpRequest getReq = HttpRequest.newBuilder()
            .uri(URI.create(downloadUrl))
            .GET()
            .timeout(Duration.ofSeconds(10))
            .build();
        http.send(getReq, HttpResponse.BodyHandlers.ofString());

        // HEAD should fail now
        test("HEAD after GET returns 401 (token consumed)", () -> {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(downloadUrl))
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(10))
                .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp.statusCode()), "401", "HEAD should return 401 after token consumed");
        });

        // GET should also fail
        test("GET after GET returns 401 (token consumed)", () -> {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(downloadUrl))
                .GET()
                .timeout(Duration.ofSeconds(10))
                .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp.statusCode()), "401", "GET should return 401 after token consumed");
        });

        log.info("");
    }

    void testHeadPreservesToken() throws Exception {
        log.info("=== Test: HEAD preserves token (multiple HEADs allowed) ===");

        String downloadUrl = getDownloadUrl(TEST_FILE_PATH);

        // Multiple HEAD requests should all succeed
        test("Multiple HEAD requests succeed", () -> {
            for (int i = 1; i <= 3; i++) {
                HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(downloadUrl))
                    .method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .timeout(Duration.ofSeconds(10))
                    .build();

                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                assertEquals(String.valueOf(resp.statusCode()), "200", "HEAD #" + i + " should return 200");
            }
        });

        // GET after multiple HEADs should still work
        test("GET after multiple HEADs still works", () -> {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(downloadUrl))
                .GET()
                .timeout(Duration.ofSeconds(10))
                .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp.statusCode()), "200", "GET should still work after HEADs");
        });

        log.info("");
    }

    void testInvalidToken() throws Exception {
        log.info("=== Test: Invalid token ===");

        String fakeUrl = EXTERNAL_URL + "/" + BACKEND_NAME + "/file/download/invalid-garbage-token?path=" +
            URLEncoder.encode(TEST_FILE_PATH, StandardCharsets.UTF_8);

        test("HEAD with invalid token returns 401", () -> {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(fakeUrl))
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(10))
                .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp.statusCode()), "401", "Invalid token should return 401");
        });

        test("GET with invalid token returns 401", () -> {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(fakeUrl))
                .GET()
                .timeout(Duration.ofSeconds(10))
                .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp.statusCode()), "401", "Invalid token should return 401");
        });

        log.info("");
    }

    void testWrongPath() throws Exception {
        log.info("=== Test: Token used with wrong path ===");

        String downloadUrl = getDownloadUrl(TEST_FILE_PATH);

        // Modify the path in the URL
        String wrongPathUrl = downloadUrl.replace(
            URLEncoder.encode(TEST_FILE_PATH, StandardCharsets.UTF_8),
            URLEncoder.encode("/dscw/README.md", StandardCharsets.UTF_8)
        );

        test("HEAD with wrong path returns 401", () -> {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(wrongPathUrl))
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(10))
                .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            assertEquals(String.valueOf(resp.statusCode()), "401", "Wrong path should return 401");
        });

        log.info("");
    }

    void testNonExistentFile() throws Exception {
        log.info("=== Test: Non-existent file ===");

        test("get_file_download_url for non-existent file returns error", () -> {
            String result = callTool("get_file_download_url", Map.of("path", "/dscw/non_existent_file_xyz.txt"));
            assertContains(result, "not found", "Should indicate file not found");
        });

        log.info("");
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    String getDownloadUrl(String path) throws Exception {
        String result = callTool("get_file_download_url", Map.of("path", path));
        return extractUrl(result);
    }

    String callTool(String toolName, Map<String, String> args) throws Exception {
        ObjectNode paramsNode = JSON.createObjectNode();
        paramsNode.put("name", toolName);

        ObjectNode argsNode = JSON.createObjectNode();
        args.forEach(argsNode::put);
        paramsNode.set("arguments", argsNode);

        ObjectNode request = JSON.createObjectNode();
        request.put("jsonrpc", "2.0");
        request.put("id", 1);
        request.put("method", "tools/call");
        request.set("params", paramsNode);

        String url = EXTERNAL_URL + "/" + BACKEND_NAME + "/mcp";
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + accessToken)
            .POST(HttpRequest.BodyPublishers.ofString(request.toString()))
            .timeout(Duration.ofSeconds(10))
            .build();

        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());

        if (resp.statusCode() != 200) {
            throw new RuntimeException("Tool call failed: " + resp.statusCode() + " " + resp.body());
        }

        JsonNode responseJson = JSON.readTree(resp.body());
        JsonNode result = responseJson.path("result");
        JsonNode content = result.path("content");

        if (content.isArray() && content.size() > 0) {
            return content.get(0).path("text").asText();
        }

        return result.toString();
    }

    String extractUrl(String text) {
        int httpsIdx = text.indexOf("https://");
        if (httpsIdx == -1) {
            throw new RuntimeException("No URL found in: " + text);
        }
        int endIdx = text.indexOf('\n', httpsIdx);
        if (endIdx == -1) endIdx = text.length();
        return text.substring(httpsIdx, endIdx).trim();
    }

    String extractQueryParam(String url, String param) {
        int idx = url.indexOf(param + "=");
        if (idx == -1) throw new RuntimeException("Missing " + param + " in: " + url);
        int start = idx + param.length() + 1;
        int end = url.indexOf('&', start);
        if (end == -1) end = url.length();
        return url.substring(start, end);
    }

    ToolSchema listDirSchema(SandboxRegistry registry) {
        ObjectNode props = JSON.createObjectNode();
        ObjectNode pathProp = props.putObject("path");
        pathProp.put("type", "string");
        pathProp.put("description", "Virtual path to list");

        ObjectNode inputSchema = JSON.createObjectNode();
        inputSchema.put("type", "object");
        inputSchema.set("properties", props);
        inputSchema.putArray("required").add("path");

        return new ToolSchema("list_dir", "List directory contents", inputSchema);
    }

    // =========================================================================
    // Test Framework
    // =========================================================================

    @FunctionalInterface
    interface TestAction {
        void run() throws Exception;
    }

    void test(String name, TestAction action) {
        try {
            action.run();
            passed.incrementAndGet();
            log.info("  [PASS] {}", name);
        } catch (AssertionError e) {
            failed.incrementAndGet();
            log.error("  [FAIL] {} - {}", name, e.getMessage());
        } catch (Exception e) {
            failed.incrementAndGet();
            log.error("  [FAIL] {} - Exception: {}", name, e.getMessage());
        }
    }

    void assertEquals(String actual, String expected, String message) {
        if (!expected.equals(actual)) {
            throw new AssertionError(message + " (expected: " + expected + ", actual: " + actual + ")");
        }
    }

    void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    void assertNotNull(Object value, String message) {
        if (value == null) {
            throw new AssertionError(message);
        }
    }

    void assertContains(String text, String substring, String message) {
        if (text == null || !text.toLowerCase().contains(substring.toLowerCase())) {
            throw new AssertionError(message + " (text does not contain '" + substring + "')");
        }
    }

    // =========================================================================
    // Cleanup
    // =========================================================================

    void cleanup() {
        log.info("Cleaning up...");

        if (backend != null) {
            backend.stop();
            log.info("  Backend stopped");
        }

        if (proxy != null) {
            proxy.stop();
            log.info("  Proxy stopped");
        }
    }

    void printSummary() {
        log.info("");
        log.info("=== Summary ===");
        log.info("Passed: {}", passed.get());
        log.info("Failed: {}", failed.get());

        if (failed.get() == 0) {
            log.info("All tests passed!");
        } else {
            log.error("Some tests failed!");
        }
    }
}
