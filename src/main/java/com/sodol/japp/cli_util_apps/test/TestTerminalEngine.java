package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sodol.japp.subapps.terminal.AnsiParser;
import com.sodol.japp.subapps.terminal.CharWidth;
import com.sodol.japp.subapps.terminal.TerminalBuffer;
import com.sodol.japp.subapps.terminal.TerminalEngine;
import com.sodol.japp.subapps.terminal.TerminalInput;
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

            // ----------------------------------------------------------------
            // T8: Windows Terminal parity, Phase 1 — device-query replies and
            //     DEC line-drawing (deterministic, parser-level).
            // ----------------------------------------------------------------
            checkReplies();
            checkLineDrawing();

            // ----------------------------------------------------------------
            // T9: keyboard input encoding (Phase 2) — deterministic, no PTY,
            //     because TerminalInput is UI-free. Includes the Ctrl+Enter fix.
            // ----------------------------------------------------------------
            checkInputEncoding();

            // T10: true 24-bit colour (Phase 3) — RGB stored/returned exactly.
            checkTruecolor();

            // T11/T12: Phase 4 — VT correctness fixes + mouse reporting (deterministic).
            checkVtFixes();
            checkMouse();
            checkOsc52();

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

        // 'A' (narrow) then 中 U+4E2D (CJK Unified — unambiguously wide) then 'B'.
        // NOTE: the test deliberately uses a CJK ideograph, NOT the media-control
        // symbols ⏸/⏵: those are East-Asian "Ambiguous" and this engine intentionally
        // treats them as WIDTH 1 (see CharWidth) so Claude Code's status line isn't
        // shifted. Using one here would (correctly) fail the width-2 mechanism check.
        parser.process("A中B");

        TerminalLine line = buffer.getLine(buffer.getTotalLines() - buffer.getRows());
        char[] cs = line.getChars();
        check("wide: cell 0 is 'A'", cs[0] == 'A');
        check("wide: cell 1 is the wide char 中", cs[1] == '中');
        check("wide: cell 2 is the spacer (\\0)", cs[2] == '\0');
        check("wide: cell 3 is 'B' (after the 2-cell wide char)", cs[3] == 'B');
        check("wide: cursor advanced by 4 columns total (1+2+1)", buffer.getCursorCol() == 4);

        check("narrow: CharWidth.of('A')==1", CharWidth.of('A') == 1);
        check("wide: CharWidth.of(U+4E2D 中)==2", CharWidth.of('中') == 2);
        // Guard the deliberate width-1 classification of the media-control symbols.
        check("ambiguous: CharWidth.of(U+23F8 ⏸)==1 (intentional)", CharWidth.of('⏸') == 1);
        check("ambiguous: CharWidth.of(U+23F5 ⏵)==1 (intentional)", CharWidth.of('⏵') == 1);
    }

    /**
     * Device-query replies (DSR / DA) must be written back via the parser's reply
     * sink — programs send these and block on the answer. Deterministic, no PTY.
     * (Phase 1 of Windows Terminal parity.)
     */
    private static void checkReplies() {
        String esc = String.valueOf((char) 0x1b);
        TerminalBuffer buffer = new TerminalBuffer(80, 25);
        AnsiParser parser = new AnsiParser(buffer);
        StringBuilder replies = new StringBuilder();
        parser.setReply(replies::append);

        // Move cursor to row 3, col 5 (CSI 3;5H), then ask for position (CSI 6n).
        replies.setLength(0);
        parser.process(esc + "[3;5H" + esc + "[6n");
        check("DSR 6n -> cursor position report (expected ESC[3;5R, got '" + replies + "')",
                replies.toString().equals(esc + "[3;5R"));

        replies.setLength(0);
        parser.process(esc + "[5n");
        check("DSR 5n -> terminal-OK (expected ESC[0n)", replies.toString().equals(esc + "[0n"));

        replies.setLength(0);
        parser.process(esc + "[c");
        check("DA1 (CSI c) -> a device-attributes reply is sent",
                replies.toString().startsWith(esc + "[?"));

        replies.setLength(0);
        parser.process(esc + "[>c");
        check("DA2 (CSI > c) -> a secondary-DA reply is sent",
                replies.toString().startsWith(esc + "[>"));

        // The secondary command space must NOT leak into SGR: CSI > 4 ; 2 m
        // (modifyOtherKeys) is swallowed here, with no reply, in this phase.
        replies.setLength(0);
        parser.process(esc + "[>4;2m");
        check("CSI > 4;2m (modifyOtherKeys) is swallowed, not treated as SGR",
                replies.length() == 0);
    }

    /**
     * G0 line drawing (ESC ( 0): the selector byte is consumed (not printed) and
     * 'q' renders as the horizontal box-drawing glyph. Deterministic, no PTY.
     */
    private static void checkLineDrawing() {
        String esc = String.valueOf((char) 0x1b);
        TerminalBuffer buffer = new TerminalBuffer(20, 3);
        AnsiParser parser = new AnsiParser(buffer);

        // Designate DEC special graphics, draw 'q', return to ASCII, draw 'X'.
        parser.process(esc + "(0" + "q" + esc + "(B" + "X");

        TerminalLine line = buffer.getLine(buffer.getTotalLines() - buffer.getRows());
        char[] cs = line.getChars();
        check("line-drawing: 'q' under ESC(0 maps to box '─' (got '" + cs[0] + "')", cs[0] == '─');
        check("line-drawing: selector '0' not leaked; cell 1 is 'X' (got '" + cs[1] + "')", cs[1] == 'X');
    }

    /**
     * Keyboard input encoding (Phase 2 — Windows Terminal parity). Deterministic and
     * UI-free: drives {@link TerminalInput} directly and the kitty handshake through the
     * parser. This is where the Ctrl+Enter fix is proven: under the kitty protocol it
     * encodes as CSI 13;5u, while legacy (no protocol negotiated) keeps it as a bare CR.
     */
    private static void checkInputEncoding() {
        String esc = String.valueOf((char) 0x1b);
        TerminalBuffer buffer = new TerminalBuffer(80, 25);
        TerminalInput.Key ENTER = TerminalInput.Key.ENTER;

        // Legacy (no protocol negotiated): Enter -> CR; Ctrl/Shift+Enter still collapse to CR.
        check("legacy: Enter -> CR",
                "\r".equals(TerminalInput.encode(ENTER, '\r', 0, false, false, false, buffer)));
        check("legacy: Ctrl+Enter -> CR (indistinguishable without a protocol)",
                "\r".equals(TerminalInput.encode(ENTER, '\r', 0, true, false, false, buffer)));
        check("legacy: Ctrl+Right -> CSI 1;5C", (esc + "[1;5C").equals(
                TerminalInput.encode(TerminalInput.Key.RIGHT, (char) 0, 0, true, false, false, buffer)));
        check("legacy: F5 -> CSI 15~", (esc + "[15~").equals(
                TerminalInput.encode(TerminalInput.Key.F5, (char) 0, 0, false, false, false, buffer)));

        // Enable kitty disambiguate (flag 1) and re-check the Enter variants.
        buffer.pushKittyFlags(1);
        check("kitty: plain Enter -> CR (unmodified stays legacy)",
                "\r".equals(TerminalInput.encode(ENTER, '\r', 0, false, false, false, buffer)));
        check("kitty: Ctrl+Enter -> CSI 13;5u", (esc + "[13;5u").equals(
                TerminalInput.encode(ENTER, '\r', 0, true, false, false, buffer)));
        check("kitty: Shift+Enter -> CSI 13;2u", (esc + "[13;2u").equals(
                TerminalInput.encode(ENTER, '\r', 0, false, true, false, buffer)));
        buffer.popKittyFlags();

        // Kitty handshake via the parser: CSI > 1 u activates flags; CSI ? u -> CSI ? 1 u reply.
        TerminalBuffer kb = new TerminalBuffer(80, 25);
        AnsiParser parser = new AnsiParser(kb);
        StringBuilder replies = new StringBuilder();
        parser.setReply(replies::append);
        parser.process(esc + "[>1u");
        check("kitty handshake: CSI >1u activates flags (kittyFlags=1)", kb.getKittyFlags() == 1);
        replies.setLength(0);
        parser.process(esc + "[?u");
        check("kitty handshake: CSI ?u -> CSI ?1u reply", replies.toString().equals(esc + "[?1u"));

        // win32-input-mode emission (Phase 2F): ESC [ Vk ; Sc ; Uc ; Kd ; Cs ; Rc _
        TerminalBuffer wb = new TerminalBuffer(80, 25);
        wb.setWin32InputMode(true);
        check("win32: 'a' -> ESC[65;0;97;1;0;1_", (esc + "[65;0;97;1;0;1_").equals(
                TerminalInput.encode(null, 'a', 'a', false, false, false, wb)));
        check("win32: Ctrl+Enter -> ESC[13;0;0;1;8;1_", (esc + "[13;0;0;1;8;1_").equals(
                TerminalInput.encode(ENTER, (char) 0, 0, true, false, false, wb)));
        // Punctuation must use VK_OEM_* — its ASCII code is another key's VK ('.' = VK_DELETE,
        // '\'' = VK_RIGHT, ',' = VK_SNAPSHOT), which made these keys untypeable.
        check("win32: '.' -> ESC[190;0;46;1;0;1_", (esc + "[190;0;46;1;0;1_").equals(
                TerminalInput.encode(null, '.', '.', false, false, false, wb)));
        check("win32: ',' -> ESC[188;0;44;1;0;1_", (esc + "[188;0;44;1;0;1_").equals(
                TerminalInput.encode(null, ',', ',', false, false, false, wb)));
        check("win32: Shift+' (\") -> ESC[222;0;34;1;16;1_", (esc + "[222;0;34;1;16;1_").equals(
                TerminalInput.encode(null, '"', '\'', false, true, false, wb)));
    }

    /**
     * True 24-bit colour (Phase 3 D): SGR 38/48;2;r;g;b must store and return the exact
     * RGB, not a 216-cube approximation. Deterministic, no PTY.
     */
    private static void checkTruecolor() {
        String esc = String.valueOf((char) 0x1b);
        TerminalBuffer buffer = new TerminalBuffer(10, 2);
        AnsiParser parser = new AnsiParser(buffer);
        parser.process(esc + "[38;2;10;20;30m" + esc + "[48;2;1;2;3mX");
        TerminalLine line = buffer.getLine(buffer.getTotalLines() - buffer.getRows());
        int fgRgb = buffer.getColorRgb(line.getFgColors()[0]);
        int bgRgb = buffer.getColorRgb(line.getBgColors()[0]);
        int wantFg = (10 << 16) | (20 << 8) | 30;
        int wantBg = (1 << 16) | (2 << 8) | 3;
        check("truecolor: fg 38;2;10;20;30 -> exact 0x" + Integer.toHexString(wantFg)
                + " (got 0x" + Integer.toHexString(fgRgb) + ")", fgRgb == wantFg);
        check("truecolor: bg 48;2;1;2;3 -> exact 0x" + Integer.toHexString(wantBg)
                + " (got 0x" + Integer.toHexString(bgRgb) + ")", bgRgb == wantBg);
    }

    /** Phase 4 VT correctness fixes: DCS swallow, REP, tab stops, DECALN, focus reporting. */
    private static void checkVtFixes() {
        String esc = String.valueOf((char) 0x1b);

        // DCS (ESC P ... ST): payload must be swallowed, not printed.
        TerminalBuffer b = new TerminalBuffer(20, 2);
        AnsiParser p = new AnsiParser(b);
        p.process("A" + esc + "Pq1;2;3" + esc + "\\" + "B");
        TerminalLine l0 = b.getLine(b.getTotalLines() - b.getRows());
        check("DCS: ESC P payload swallowed -> 'A''B' (got '" + l0.getChar(0) + l0.getChar(1) + "')",
                l0.getChar(0) == 'A' && l0.getChar(1) == 'B');

        // REP (CSI b): 'X' then CSI 3 b -> four X's.
        TerminalBuffer b2 = new TerminalBuffer(20, 2);
        AnsiParser p2 = new AnsiParser(b2);
        p2.process("X" + esc + "[3b");
        TerminalLine l2 = b2.getLine(b2.getTotalLines() - b2.getRows());
        check("REP: 'X' + CSI 3 b -> 'XXXX'",
                l2.getChar(0) == 'X' && l2.getChar(1) == 'X' && l2.getChar(2) == 'X' && l2.getChar(3) == 'X');

        // Tab stops (TBC clear-all + HTS at col 5): tab from home lands on column 5.
        TerminalBuffer b3 = new TerminalBuffer(20, 2);
        AnsiParser p3 = new AnsiParser(b3);
        p3.process(esc + "[3g" + esc + "[1;6H" + esc + "H" + esc + "[1;1H" + "\t");
        check("tab stops: TBC + HTS at col 5, tab from home -> col 5 (got " + b3.getCursorCol() + ")",
                b3.getCursorCol() == 5);

        // DECALN (ESC # 8): fills the viewport with 'E'.
        TerminalBuffer b4 = new TerminalBuffer(5, 2);
        AnsiParser p4 = new AnsiParser(b4);
        p4.process(esc + "#8");
        TerminalLine l4 = b4.getLine(b4.getTotalLines() - b4.getRows());
        check("DECALN: ESC # 8 fills with 'E'", l4.getChar(0) == 'E' && l4.getChar(4) == 'E');

        // Focus reporting flag via DECSET 1004.
        TerminalBuffer b5 = new TerminalBuffer(10, 2);
        AnsiParser p5 = new AnsiParser(b5);
        p5.process(esc + "[?1004h");
        check("focus reporting: ESC[?1004h sets the flag", b5.isFocusReporting());
    }

    /** Phase 4 F: mouse mode negotiation (parser) + SGR (1006) event encoding (TerminalInput). */
    private static void checkMouse() {
        String esc = String.valueOf((char) 0x1b);
        TerminalBuffer b = new TerminalBuffer(80, 25);
        AnsiParser p = new AnsiParser(b);
        check("mouse: off by default", !b.isMouseReporting());
        p.process(esc + "[?1000h");
        check("mouse: ESC[?1000h enables tracking (mode 1000)", b.isMouseReporting() && b.getMouseMode() == 1000);
        p.process(esc + "[?1006h");
        check("mouse: ESC[?1006h selects SGR encoding", b.isMouseSgr());
        p.process(esc + "[?1000l");
        check("mouse: ESC[?1000l disables tracking", !b.isMouseReporting());

        check("mouse: SGR left press 5,3 -> CSI <0;5;3M", (esc + "[<0;5;3M").equals(
                TerminalInput.encodeMouseSgr(0, 5, 3, true, false, false, false, false)));
        check("mouse: SGR left release 5,3 -> CSI <0;5;3m", (esc + "[<0;5;3m").equals(
                TerminalInput.encodeMouseSgr(0, 5, 3, false, false, false, false, false)));
        check("mouse: SGR ctrl+left drag -> bits 0+32+16=48 (CSI <48;5;3M)", (esc + "[<48;5;3M").equals(
                TerminalInput.encodeMouseSgr(0, 5, 3, true, true, true, false, false)));
    }

    /** Phase 4 H: OSC 52 clipboard write — base64 payload decoded and delivered. */
    private static void checkOsc52() {
        String esc = String.valueOf((char) 0x1b);
        TerminalBuffer b = new TerminalBuffer(20, 2);
        AnsiParser p = new AnsiParser(b);
        StringBuilder got = new StringBuilder();
        p.setOnClipboardSet(got::append);
        String b64 = java.util.Base64.getEncoder().encodeToString(
                "hello clip".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        p.process(esc + "]52;c;" + b64 + esc + "\\");
        check("OSC 52: clipboard set decodes base64 -> 'hello clip' (got '" + got + "')",
                got.toString().equals("hello clip"));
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
