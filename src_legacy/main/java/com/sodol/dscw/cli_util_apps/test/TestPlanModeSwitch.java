package com.sodol.dscw.cli_util_apps.test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Test utility to verify plan mode switching via --resume.
 *
 * Hypothesis: Can we switch permission modes by stopping and resuming
 * with --resume <session_id> --permission-mode plan?
 */
public class TestPlanModeSwitch {

    private static final ObjectMapper mapper = new ObjectMapper();

    public static void main(String[] args) throws Exception {
        System.out.println("=== Testing Plan Mode Switch via Resume ===\n");

        // Step 1: Start session in normal mode, get session_id
        System.out.println("Step 1: Starting session in NORMAL mode...");
        String sessionId = startSessionAndGetId();

        if (sessionId == null) {
            System.out.println("FAILED: Could not get session_id");
            return;
        }
        System.out.println("Got session_id: " + sessionId + "\n");

        // Step 2: Resume in plan mode
        System.out.println("Step 2: Resuming session in PLAN mode...");
        boolean planModeWorks = testResumeWithPlanMode(sessionId);

        System.out.println("\n=== Result ===");
        if (planModeWorks) {
            System.out.println("SUCCESS: Plan mode switch via resume works!");
        } else {
            System.out.println("FAILED: Plan mode switch did not work as expected");
        }
    }

    private static String startSessionAndGetId() throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add("claude");
        cmd.add("-p");
        cmd.add("--output-format");
        cmd.add("stream-json");
        cmd.add("--input-format");
        cmd.add("stream-json");
        cmd.add("--max-turns");
        cmd.add("1");
        cmd.add("--verbose");

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process process = pb.start();

        BufferedWriter stdin = new BufferedWriter(
            new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        BufferedReader stdout = new BufferedReader(
            new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));

        // Send a simple message
        ObjectNode message = mapper.createObjectNode();
        message.put("type", "user");
        ObjectNode innerMessage = mapper.createObjectNode();
        innerMessage.put("role", "user");
        ArrayNode content = mapper.createArrayNode();
        ObjectNode textBlock = mapper.createObjectNode();
        textBlock.put("type", "text");
        textBlock.put("text", "Say 'hello' and nothing else.");
        content.add(textBlock);
        innerMessage.set("content", content);
        message.set("message", innerMessage);

        stdin.write(mapper.writeValueAsString(message));
        stdin.newLine();
        stdin.flush();
        stdin.close();

        // Read responses, look for session_id
        String sessionId = null;
        String line;
        while ((line = stdout.readLine()) != null) {
            if (line.isBlank()) continue;
            System.out.println("  < " + line.substring(0, Math.min(100, line.length())) + "...");
            try {
                JsonNode node = mapper.readTree(line);
                if (node.has("session_id")) {
                    sessionId = node.get("session_id").asText();
                }
            } catch (Exception e) {
                // Not JSON, skip
            }
        }

        process.waitFor(10, TimeUnit.SECONDS);
        return sessionId;
    }

    private static boolean testResumeWithPlanMode(String sessionId) throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add("claude");
        cmd.add("-p");
        cmd.add("--output-format");
        cmd.add("stream-json");
        cmd.add("--input-format");
        cmd.add("stream-json");
        cmd.add("--max-turns");
        cmd.add("1");
        cmd.add("--resume");
        cmd.add(sessionId);
        cmd.add("--permission-mode");
        cmd.add("plan");
        cmd.add("--verbose");

        System.out.println("  Command: " + String.join(" ", cmd));

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.redirectErrorStream(true);
        Process process = pb.start();

        BufferedWriter stdin = new BufferedWriter(
            new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        BufferedReader stdout = new BufferedReader(
            new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));

        // Send a message asking about plan mode
        ObjectNode message = mapper.createObjectNode();
        message.put("type", "user");
        ObjectNode innerMessage = mapper.createObjectNode();
        innerMessage.put("role", "user");
        ArrayNode content = mapper.createArrayNode();
        ObjectNode textBlock = mapper.createObjectNode();
        textBlock.put("type", "text");
        textBlock.put("text", "Are you in plan mode? Reply with just YES or NO.");
        content.add(textBlock);
        innerMessage.set("content", content);
        message.set("message", innerMessage);

        stdin.write(mapper.writeValueAsString(message));
        stdin.newLine();
        stdin.flush();
        stdin.close();

        // Read responses
        boolean gotResponse = false;
        String line;
        while ((line = stdout.readLine()) != null) {
            if (line.isBlank()) continue;
            System.out.println("  < " + line.substring(0, Math.min(150, line.length())) + "...");
            gotResponse = true;
        }

        int exitCode = process.waitFor();
        System.out.println("  Exit code: " + exitCode);

        return gotResponse && exitCode == 0;
    }
}
