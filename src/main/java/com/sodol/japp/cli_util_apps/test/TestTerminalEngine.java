package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sodol.japp.subapps.terminal.AnsiParser;
import com.sodol.japp.subapps.terminal.CharWidth;
import com.sodol.japp.subapps.terminal.TerminalBuffer;
import com.sodol.japp.subapps.terminal.TerminalEngine;
import com.sodol.japp.subapps.terminal.TerminalLine;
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
            // T1b: default-cell colors resolve to the LIGHT theme's fg/bg, not
            //      to ANSI palette index 0/7. (Regression guard for the
            //      light/dark default-color fix.)
            // ----------------------------------------------------------------
            TerminalBuffer buffer = engine.getBuffer();
            synchronized (buffer) {
                int defaultBgRgb = buffer.getColorRgb(TerminalBuffer.DEFAULT_BG);
                int defaultFgRgb = buffer.getColorRgb(TerminalBuffer.DEFAULT_FG);
                check("LIGHT default bg resolves to white (0xFFFFFF), got 0x"
                                + Integer.toHexString(defaultBgRgb),
                        defaultBgRgb == 0xFFFFFF);
                check("LIGHT default fg resolves to black (0x000000), got 0x"
                                + Integer.toHexString(defaultFgRgb),
                        defaultFgRgb == 0x000000);
            }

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
            // T3b: backspace diagnostic — type a word at the prompt (no Enter),
            //      then send ONE backspace (0x08) and observe how many chars the
            //      buffer loses. The prompt line should lose exactly one char.
            // ----------------------------------------------------------------
            engine.write("ABCDEFGH");
            sleep(400);
            String beforeBs = promptLine(engine);
            engine.write("");  // DEL (0x7f) — try as backspace key byte
            sleep(400);
            String afterBs = promptLine(engine);
            log.info("DEL(0x7f): BEFORE=[{}]  AFTER=[{}]", beforeBs, afterBs);
            int delta = beforeBs.length() - afterBs.length();
            check("single DEL(0x7f) removes exactly 1 char (delta=" + delta + ")", delta == 1);
            engine.write("\r");  // clear the prompt line
            sleep(200);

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

            // ----------------------------------------------------------------
            // T6: alternate screen (interactive-app support) — deterministic,
            //     parser-level (no ConPTY). A TUI switches to the alt screen,
            //     draws, then exits; the primary screen must be restored.
            // ----------------------------------------------------------------
            checkAlternateScreen();

            // ----------------------------------------------------------------
            // T7: wide-character handling (interactive-app support)
            // ----------------------------------------------------------------
            checkWideChars();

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

    /**
     * Deterministic alternate-screen check at the parser/buffer level (no PTY).
     * Verifies a full-screen app's draw is isolated and the primary screen is
     * restored on exit — the core requirement for interactive TUIs.
     */
    private static void checkAlternateScreen() {
        String esc = String.valueOf((char) 0x1b);
        TerminalBuffer buffer = new TerminalBuffer(40, 10);
        AnsiParser parser = new AnsiParser(buffer);

        // Draw on the primary screen.
        parser.process("PRIMARY-LINE");
        boolean primaryThere = bufferText(buffer).contains("PRIMARY-LINE");

        // Enter alternate screen and draw something else.
        parser.process(esc + "[?1049h");
        parser.process("ALT-SCREEN-CONTENT");
        String altText = bufferText(buffer);
        boolean altShown = altText.contains("ALT-SCREEN-CONTENT");
        boolean primaryHiddenOnAlt = !altText.contains("PRIMARY-LINE");

        // Leave alternate screen — primary must come back, alt content gone.
        parser.process(esc + "[?1049l");
        String restored = bufferText(buffer);
        boolean primaryRestored = restored.contains("PRIMARY-LINE");
        boolean altGone = !restored.contains("ALT-SCREEN-CONTENT");

        check("alt-screen: primary drawn before switch", primaryThere);
        check("alt-screen: alt content shown on alt screen", altShown);
        check("alt-screen: primary hidden while on alt screen", primaryHiddenOnAlt);
        check("alt-screen: primary restored after leaving alt screen", primaryRestored);
        check("alt-screen: alt content gone after leaving alt screen", altGone);
    }

    /**
     * Wide characters occupy two cells: the cursor advances by 2 and the
     * trailing cell is a '\0' spacer. Parser/buffer level, deterministic.
     */
    private static void checkWideChars() {
        TerminalBuffer buffer = new TerminalBuffer(20, 3);
        AnsiParser parser = new AnsiParser(buffer);

        // 'A' (narrow) then ⏸ U+23F8 (wide) then 'B'.
        parser.process("A⏸B");

        TerminalLine line = buffer.getLine(buffer.getTotalLines() - buffer.getRows());
        char[] cs = line.getChars();
        check("wide: cell 0 is 'A'", cs[0] == 'A');
        check("wide: cell 1 is the wide char ⏸", cs[1] == '⏸');
        check("wide: cell 2 is the spacer (\\0)", cs[2] == '\0');
        check("wide: cell 3 is 'B' (after the 2-cell wide char)", cs[3] == 'B');
        check("wide: cursor advanced by 4 columns total (1+2+1)", buffer.getCursorCol() == 4);

        check("narrow: CharWidth.of('A')==1", CharWidth.of('A') == 1);
        check("wide: CharWidth.of(U+23F8)==2", CharWidth.of('⏸') == 2);
        check("wide: CharWidth.of(U+23F5)==2", CharWidth.of('⏵') == 2);
    }

    private static String bufferText(TerminalBuffer buffer) {
        StringBuilder sb = new StringBuilder();
        synchronized (buffer) {
            int total = buffer.getTotalLines();
            for (int i = 0; i < total; i++) {
                TerminalLine line = buffer.getLine(i);
                if (line != null) sb.append(line.getChars());
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    /** Last non-empty line of the buffer (the current prompt/input line). */
    private static String promptLine(TerminalEngine engine) {
        String[] lines = engine.snapshotLines();
        for (int i = lines.length - 1; i >= 0; i--) {
            if (!lines[i].isEmpty()) {
                return lines[i];
            }
        }
        return "";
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
