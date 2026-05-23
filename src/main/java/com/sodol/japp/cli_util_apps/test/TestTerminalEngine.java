package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sodol.japp.subapps.terminal.TerminalEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Headless verification of {@link TerminalEngine}: drives a real cmd.exe via
 * ConPTY (no UI) and asserts on the resulting screen buffer.
 *
 * Run via Java source mode so it picks up freshly compiled classes from out/.
 * All PTY I/O is logged at TRACE (see TerminalEngine); this util logs results.
 */
public class TestTerminalEngine {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

    private static int passed = 0;
    private static int failed = 0;
    private static final List<String> report = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, TestTerminalEngine.class, Level.TRACE);
        log.info("=== TerminalEngine headless verification ===");

        TerminalEngine engine = new TerminalEngine(80, 25);
        try {
            // ----------------------------------------------------------------
            // T1: engine starts a real shell
            // ----------------------------------------------------------------
            engine.start("cmd.exe");
            sleep(800);  // let cmd print its banner + prompt
            check("engine running after start", engine.isRunning());

            // ----------------------------------------------------------------
            // T2: a command we send is echoed/executed and its output lands in
            //     the buffer
            // ----------------------------------------------------------------
            engine.write("echo HEADLESS_MARKER_123\r");
            boolean sawMarker = waitForText(engine, "HEADLESS_MARKER_123", 3000);
            check("buffer contains echoed command output 'HEADLESS_MARKER_123'", sawMarker);

            // ----------------------------------------------------------------
            // T3: a second command runs after the first
            // ----------------------------------------------------------------
            engine.write("echo SECOND_LINE_OK\r");
            boolean sawSecond = waitForText(engine, "SECOND_LINE_OK", 3000);
            check("buffer contains second command output 'SECOND_LINE_OK'", sawSecond);

            // ----------------------------------------------------------------
            // T4: resize keeps the engine running and updates buffer dimensions
            // ----------------------------------------------------------------
            engine.resize(100, 40);
            check("buffer cols updated after resize", engine.getBuffer().getCols() == 100);
            check("buffer rows updated after resize", engine.getBuffer().getRows() == 40);
            check("engine still running after resize", engine.isRunning());

            // ----------------------------------------------------------------
            // T5: stop terminates cleanly
            // ----------------------------------------------------------------
            engine.stop();
            check("engine not running after stop", !engine.isRunning());

            // Dump a snapshot of what the shell produced (for the report)
            dumpSnapshot(engine);

        } finally {
            if (engine.isRunning()) {
                engine.stop();
            }
        }

        log.info("=== Results: passed={}, failed={} ===", passed, failed);
        writeReport();

        if (failed > 0) {
            System.exit(1);
        }
    }

    /**
     * Poll the engine buffer until the given text appears or the timeout elapses.
     */
    private static boolean waitForText(TerminalEngine engine, String needle, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (engine.snapshotText().contains(needle)) {
                return true;
            }
            sleep(50);
        }
        return false;
    }

    private static void dumpSnapshot(TerminalEngine engine) {
        log.info("--- buffer snapshot ---");
        for (String line : engine.snapshotLines()) {
            if (!line.isEmpty()) {
                log.info("| {}", line);
                report.add("    " + line);
            }
        }
        log.info("--- end snapshot ---");
    }

    private static void check(String label, boolean condition) {
        if (condition) {
            passed++;
            log.info("PASS  {}", label);
            report.add("PASS  " + label);
        } else {
            failed++;
            log.error("FAIL  {}", label);
            report.add("FAIL  " + label);
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void writeReport() {
        try {
            Path dir = WORKING_DIR.resolve("test_reports");
            Files.createDirectories(dir);
            String ts = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy_MM_dd__HH_mm_ss"));
            Path file = dir.resolve("TestTerminalEngine_" + ts + ".md");

            StringBuilder sb = new StringBuilder();
            sb.append("# TestTerminalEngine report\n\n");
            sb.append("Date: ").append(LocalDateTime.now()).append("\n\n");
            sb.append("Result: passed=").append(passed).append(", failed=").append(failed).append("\n\n");
            sb.append("## Checks and snapshot\n\n");
            for (String line : report) {
                sb.append(line).append("\n");
            }
            Files.writeString(file, sb.toString());
            log.info("Report written: {}", file);
        } catch (Exception e) {
            log.error("Failed to write report", e);
        }
    }
}
