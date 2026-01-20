package com.sodol.dscw.cli_util_apps.test;

import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Test MinimalStdioMcp launched directly from source (no compilation).
 *
 * <p>Java 25: Multi-file source execution (JEP 458) is standard.
 * No special treatment needed to run from source — Java automatically
 * finds and compiles dependent source files in the same source tree.
 */
public class Run_DevMcp_Stdio_Test {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path PROJECT_ROOT = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");
    private static final String MINIMAL_MCP_SOURCE = "src/main/java/com/sodol/dscw/mcp/dev_mcp/MinimalStdioMcp.java";

    public static void main(String[] args) throws Exception {
        AppLogger.initialize(PROJECT_ROOT, Run_DevMcp_Stdio_Test.class);

        log.info("=== MinimalStdioMcp Source Test ===");

        Process process = launchMinimalMcp();
        testInitialize(process);
        testToolsList(process);
        testEchoTool(process);
        cleanup(process);

        log.info("=== All tests passed ===");
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // LAUNCH
    // ═══════════════════════════════════════════════════════════════════════════

    private static Process launchMinimalMcp() throws Exception {
        log.info("Launching MinimalStdioMcp from source...");

        ProcessBuilder pb = new ProcessBuilder(
            "java",
            "-cp", "lib/*",
            MINIMAL_MCP_SOURCE,
            "--wd", PROJECT_ROOT.toString()
        );
        pb.directory(PROJECT_ROOT.toFile());
        pb.redirectErrorStream(false);

        Process process = pb.start();

        startStderrReader(process);

        Thread.sleep(1000);

        if (!process.isAlive()) {
            throw new RuntimeException("Process died on startup");
        }

        log.info("PID: {}", process.pid());
        return process;
    }

    private static void startStderrReader(Process process) {
        Thread stderrThread = new Thread(() -> {
            try (BufferedReader stderr = new BufferedReader(
                    new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = stderr.readLine()) != null) {
                    log.info("[MinimalMcp STDERR] {}", line);
                }
            } catch (IOException ignored) {}
        }, "stderr-reader");
        stderrThread.setDaemon(true);
        stderrThread.start();
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // IO
    // ═══════════════════════════════════════════════════════════════════════════

    private static void sendRequest(Process process, String json) throws Exception {
        OutputStream stdin = process.getOutputStream();
        stdin.write((json + "\n").getBytes(StandardCharsets.UTF_8));
        stdin.flush();
        log.info("SENT: {}", json);
    }

    private static String readResponse(Process process) throws Exception {
        BufferedReader stdout = new BufferedReader(
            new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)
        );

        long deadline = System.currentTimeMillis() + 60_000;
        while (System.currentTimeMillis() < deadline) {
            if (stdout.ready()) {
                String line = stdout.readLine();
                if (line != null && !line.isEmpty()) {
                    log.info("RECV: {}", line);
                    return line;
                }
            }
            Thread.sleep(50);
        }
        throw new RuntimeException("Timeout waiting for response");
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // TESTS
    // ═══════════════════════════════════════════════════════════════════════════

    private static void testInitialize(Process process) throws Exception {
        log.info("Test: initialize");

        String request = """
            {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"clientInfo":{"name":"test","version":"1.0"}}}""";
        sendRequest(process, request);

        String response = readResponse(process);
        assertContains(response, "\"protocolVersion\"");
        assertContains(response, "\"serverInfo\"");
        log.info("PASS");

        sendRequest(process, """
            {"jsonrpc":"2.0","method":"notifications/initialized"}""");
        Thread.sleep(100);
    }

    private static void testToolsList(Process process) throws Exception {
        log.info("Test: tools/list");

        String request = """
            {"jsonrpc":"2.0","id":2,"method":"tools/list"}""";
        sendRequest(process, request);

        String response = readResponse(process);
        assertContains(response, "\"echo\"");
        assertContains(response, "\"server_status\"");
        log.info("PASS");
    }

    private static void testEchoTool(Process process) throws Exception {
        log.info("Test: tools/call echo");

        String request = """
            {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"echo","arguments":{"message":"hello"}}}""";
        sendRequest(process, request);

        String response = readResponse(process);
        assertContains(response, "Echo: hello");
        log.info("PASS");
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // UTIL
    // ═══════════════════════════════════════════════════════════════════════════

    private static void assertContains(String actual, String expected) {
        log.info("ASSERT: response contains \"{}\"", expected);
        if (!actual.contains(expected)) {
            log.error("FAIL: Expected response to contain: {}", expected);
            log.error("FAIL: Actual response: {}", actual);
            throw new AssertionError("Expected response to contain: " + expected + "\nActual: " + actual);
        }
        log.info("ASSERT: OK");
    }

    private static void cleanup(Process process) {
        log.info("Cleanup...");
        process.destroyForcibly();
        log.info("Process destroyed");
    }
}
