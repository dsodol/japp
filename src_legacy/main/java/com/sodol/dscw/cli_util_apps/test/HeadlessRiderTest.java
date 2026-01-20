package com.sodol.dscw.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.dscw.subapps.headlessrider.ChatMessage;
import com.sodol.dscw.subapps.headlessrider.engine.EngineListener;
import com.sodol.dscw.subapps.headlessrider.engine.EngineOptions;
import com.sodol.dscw.subapps.headlessrider.engine.EngineState;
import com.sodol.dscw.subapps.headlessrider.engine.HeadlessRiderEngine;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

/**
 * CLI utility to test HeadlessRiderEngine standalone (without DSBaseApp).
 *
 * Usage:
 *   Run via runJavaUtilityClassWithoutCompilation
 *   Connects with "r" as initial prompt, waits for response, then exits.
 *
 * @see <a href="https://code.claude.com/docs/en/headless">Claude Code Headless Mode</a>
 */
public class HeadlessRiderTest implements EngineListener {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");
    private static final Path PROJECT_PATH = WORKING_DIR;  // Test with dscw project itself

    private HeadlessRiderEngine engine;

    public static void main(String[] args) throws Exception {
        // Initialize logging
        AppLogger.initializeWithConsole(WORKING_DIR, HeadlessRiderTest.class, Level.INFO);

        // Set Globals working directory (required by SessionStore)
        //this.getApp().setWorkingDirectory(WORKING_DIR);

        new HeadlessRiderTest().run();
    }

    private void run() throws Exception {
        System.out.println("=== HeadlessRider Engine Test ===");
        System.out.println("Project: " + PROJECT_PATH);
        System.out.println();

        // Create engine
        engine = new HeadlessRiderEngine("cli-test");
        engine.addListener(this);

        System.out.println("State: " + engine.getState());
        System.out.println();

        // Connect with "r" as initial prompt (passed via stdin)
        System.out.println("Connecting to Claude Code with initial prompt: 'r'");
        EngineOptions options = EngineOptions.withInitialPrompt("r");
        engine.connect(PROJECT_PATH, options);

        // Wait for response (state goes BUSY immediately, then READY when done)
        System.out.println("Waiting for response...");
        waitForState(EngineState.READY, 120000);  // 2 min timeout

        if (engine.getState() != EngineState.READY) {
            System.err.println("Failed. State: " + engine.getState());
            engine.disconnect();
            return;
        }

        // Check result
        int messageCount = engine.getMessageCount();
        System.out.println();
        System.out.println("=== Test Complete ===");
        System.out.println("Messages in conversation: " + messageCount);
        System.out.println("Session ID: " + engine.getSessionId());

        // Disconnect
        System.out.println("Disconnecting...");
        engine.disconnect();
        System.out.println("Done.");
    }

    private void waitForState(EngineState target, long timeoutMs) {
        long start = System.currentTimeMillis();
        while (engine.getState() != target) {
            if (System.currentTimeMillis() - start > timeoutMs) {
                System.err.println("Timeout waiting for state " + target);
                break;
            }
            if (!engine.isProcessRunning()) {
                System.err.println("Process died while waiting for state " + target);
                break;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    // =========================================================================
    // EngineListener
    // =========================================================================

    @Override
    public void onStateChanged(EngineState oldState, EngineState newState) {
        System.out.println("[State: " + oldState + " -> " + newState + "]");
    }

    @Override
    public void onMessage(ChatMessage message) {
        String prefix = switch (message.role()) {
            case USER -> "[You]";
            case ASSISTANT -> "[Claude]";
            case SYSTEM -> "[System]";
        };

        // Print message (truncate if very long)
        String content = message.content();
        if (content == null) content = "";
        if (content.length() > 500) {
            content = content.substring(0, 500) + "... [truncated, " + message.content().length() + " chars]";
        }
        System.out.println(prefix + " " + content);
    }

    @Override
    public void onRawMessage(String json) {
        // Don't print raw JSON - too verbose
    }

    @Override
    public void onSessionStarted(String sessionId) {
        System.out.println("[Session: " + sessionId + "]");
    }

    @Override
    public void onSessionEnded() {
        System.out.println("[Session ended]");
    }

    @Override
    public void onError(String error) {
        System.err.println("[Error] " + error);
    }
}
