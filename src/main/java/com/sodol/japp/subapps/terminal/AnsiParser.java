package com.sodol.japp.subapps.terminal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * ANSI/VT100 escape sequence parser.
 * Parses input stream and emits terminal operations.
 */
public class AnsiParser {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final TerminalBuffer buffer;
    private final StringBuilder escapeBuffer = new StringBuilder();
    private State state = State.GROUND;

    // ESC (0x1b) and the CSI introducer, built from the code point so no literal
    // unicode escape sits in source (and so replies don't depend on a constant).
    private static final char ESC = (char) 0x1b;
    private static final String CSI = ESC + "[";

    // Callbacks for OSC commands
    private Consumer<String> onWorkingDirectoryChanged;
    private Consumer<String> onTitleChanged;

    // Reply channel: the parser writes responses (device-status/attributes, and
    // later keyboard-protocol handshakes) back toward the child via this sink.
    // Null until wired by the engine; deterministic parser tests can set their own.
    private Consumer<String> reply;

    // OSC 52: the app asked to put text on the system clipboard (decoded from base64).
    private Consumer<String> onClipboardSet;

    // G0 charset designation: true when DEC Special Graphics (line drawing) is
    // selected via ESC ( 0; printable ASCII is then mapped to box-drawing glyphs.
    private boolean g0LineDrawing = false;

    private enum State {
        GROUND,      // Normal text
        ESCAPE,      // Just saw ESC
        CSI,         // Control Sequence Introducer (ESC [)
        OSC,         // Operating System Command (ESC ])
        OSC_STRING,  // Reading OSC string content
        CHARSET_G0,  // ESC ( <sel> — designate G0 charset
        CHARSET_G1,  // ESC ) <sel> — designate G1 charset
        DCS,         // DCS/APC/PM string — swallow payload until ST/BEL
        DCS_ESC,     // saw ESC inside a DCS/APC/PM string (maybe ST)
        HASH         // ESC # <n> — DECALN / line-size intro
    }

    public AnsiParser(TerminalBuffer buffer) {
        this.buffer = buffer;
    }

    /**
     * Set callback for working directory changes (OSC 7).
     * Called with the new directory path when shell reports CWD.
     */
    public void setOnWorkingDirectoryChanged(Consumer<String> callback) {
        this.onWorkingDirectoryChanged = callback;
    }

    /**
     * Set callback for title changes (OSC 0, 1, 2).
     * Called with the new title when shell sets window title.
     */
    public void setOnTitleChanged(Consumer<String> callback) {
        this.onTitleChanged = callback;
    }

    /**
     * Set the reply sink. The parser writes device-query responses (DSR/DA) and,
     * in later phases, keyboard-protocol handshake replies here; the engine routes
     * them to the child's input. Null disables replies (e.g. pure buffer tests).
     */
    public void setReply(Consumer<String> reply) {
        this.reply = reply;
    }

    /** Set the callback for OSC 52 clipboard writes (called with the decoded UTF-8 text). */
    public void setOnClipboardSet(Consumer<String> callback) {
        this.onClipboardSet = callback;
    }

    /**
     * Process input string through the parser.
     */
    public void process(String input) {
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            processChar(c);
        }
    }

    private void processChar(char c) {
        switch (state) {
            case GROUND:
                if (c == '\u001b') {  // ESC
                    state = State.ESCAPE;
                    escapeBuffer.setLength(0);
                } else if (c == '\r') {
                    buffer.carriageReturn();
                } else if (c == '\n') {
                    buffer.lineFeed();
                } else if (c == '\b') {
                    buffer.backspace();
                } else if (c == '\t') {
                    buffer.tab();
                } else if (c == '\007') {  // BEL
                    // Bell - ignore for now
                } else if (c >= ' ' || c == '\0') {
                    buffer.putChar(g0LineDrawing ? mapLineDrawing(c) : c);
                }
                break;

            case ESCAPE:
                if (c == '[') {
                    state = State.CSI;
                    escapeBuffer.setLength(0);
                } else if (c == ']') {
                    state = State.OSC;
                    escapeBuffer.setLength(0);
                } else if (c == '(') {
                    // Designate G0 — the selector byte follows; consume it.
                    state = State.CHARSET_G0;
                } else if (c == ')') {
                    // Designate G1 — the selector byte follows; consume it.
                    state = State.CHARSET_G1;
                } else if (c == 'M') {
                    // Reverse index
                    buffer.reverseIndex();
                    state = State.GROUND;
                } else if (c == 'D') {
                    // Index (line feed)
                    buffer.lineFeed();
                    state = State.GROUND;
                } else if (c == 'E') {
                    // Next line
                    buffer.carriageReturn();
                    buffer.lineFeed();
                    state = State.GROUND;
                } else if (c == '7') {
                    // Save cursor
                    buffer.saveCursor();
                    state = State.GROUND;
                } else if (c == '8') {
                    // Restore cursor
                    buffer.restoreCursor();
                    state = State.GROUND;
                } else if (c == 'c') {
                    // RIS — full terminal reset
                    buffer.reset();
                    state = State.GROUND;
                } else if (c == 'H') {
                    // HTS — set a horizontal tab stop at the cursor
                    buffer.setTabStop();
                    state = State.GROUND;
                } else if (c == '#') {
                    // ESC # <n> intro (8 = DECALN alignment test) — next byte selects
                    state = State.HASH;
                } else if (c == '=') {
                    // Application keypad mode - ignore
                    state = State.GROUND;
                } else if (c == '>') {
                    // Normal keypad mode - ignore
                    state = State.GROUND;
                } else if (c == 'P' || c == '_' || c == '^') {
                    // DCS (ESC P) / APC (ESC _) / PM (ESC ^): swallow the string until
                    // ST or BEL so its payload (sixel, DECRQSS, etc.) never prints as text.
                    state = State.DCS;
                } else {
                    // Unknown escape, emit as text
                    buffer.putChar('\u001b');
                    buffer.putChar(c);
                    state = State.GROUND;
                }
                break;

            case CSI:
                if (c >= 0x40 && c <= 0x7E) {
                    // Final byte - execute CSI sequence
                    executeCsi(escapeBuffer.toString(), c);
                    state = State.GROUND;
                } else {
                    // Parameter or intermediate byte
                    escapeBuffer.append(c);
                }
                break;

            case CHARSET_G0:
                // '0' = DEC Special Graphics (line drawing); 'B'/'A'/others = ASCII-ish.
                g0LineDrawing = (c == '0');
                state = State.GROUND;
                break;

            case CHARSET_G1:
                // We render from G0 only; just consume the selector so it can't leak as text.
                state = State.GROUND;
                break;

            case DCS:
                // Swallow DCS/APC/PM payload; BEL or ST (ESC \) terminates the string.
                if (c == '\007') {
                    state = State.GROUND;
                } else if (c == ESC) {
                    state = State.DCS_ESC;
                }
                break;

            case DCS_ESC:
                // ESC inside the string: '\' completes ST; anything else stays in the string.
                state = (c == '\\') ? State.GROUND : State.DCS;
                break;

            case HASH:
                // ESC # 8 = DECALN (fill screen with 'E'); other selectors are consumed.
                if (c == '8') {
                    buffer.decAlign();
                }
                state = State.GROUND;
                break;

            case OSC:
                if (c == '\007') {  // BEL terminates OSC
                    executeOsc(escapeBuffer.toString());
                    state = State.GROUND;
                } else if (c == '\u001b') {
                    state = State.OSC_STRING;
                } else {
                    escapeBuffer.append(c);
                }
                break;

            case OSC_STRING:
                if (c == '\\') {
                    // ST (String Terminator) - ESC \
                    executeOsc(escapeBuffer.toString());
                    state = State.GROUND;
                } else {
                    // Not ST, add ESC and this char to buffer
                    escapeBuffer.append('\u001b');
                    escapeBuffer.append(c);
                    state = State.OSC;
                }
                break;
        }
    }

    /**
     * DEC Special Graphics (VT100 line-drawing) glyph for an ASCII code in the
     * 0x60-0x7e range, else the character unchanged. Used while G0 line drawing
     * is designated (ESC ( 0), so box-drawing TUIs render correctly.
     */
    private static char mapLineDrawing(char c) {
        switch (c) {
            case '`': return '◆';
            case 'a': return '▒';
            case 'f': return '°';
            case 'g': return '±';
            case 'j': return '┘';
            case 'k': return '┐';
            case 'l': return '┌';
            case 'm': return '└';
            case 'n': return '┼';
            case 'q': return '─';
            case 't': return '├';
            case 'u': return '┤';
            case 'v': return '┴';
            case 'w': return '┬';
            case 'x': return '│';
            case 'y': return '≤';
            case 'z': return '≥';
            case '{': return 'π';
            case '|': return '≠';
            case '}': return '£';
            case '~': return '·';
            default:  return c;
        }
    }

    private void executeCsi(String params, char command) {
        // log.trace("CSI: params='{}', command='{}'", params, command);

        // The prefix selects the command space. '?' (DEC private) still falls
        // through to the primary switch below (mode set/reset etc.). '>' (secondary)
        // and '=' (tertiary) are SEPARATE spaces and must NOT reach primary commands
        // such as SGR ('m') — e.g. modifyOtherKeys is CSI > 4 ; 2 m — so they are
        // handled and returned here.
        boolean privateMode = params.startsWith("?");
        boolean secondary = params.startsWith(">");
        boolean tertiary = params.startsWith("=");
        boolean kittyPop = params.startsWith("<");
        if (privateMode || secondary || tertiary || kittyPop) {
            params = params.substring(1);
        }

        // Parse parameters
        int[] args = parseParams(params);

        // --- Kitty keyboard protocol negotiation (final byte 'u') ---
        //   CSI ? u            query active flags -> reply CSI ? <flags> u
        //   CSI > flags u      push current flags, activate new set
        //   CSI < u            pop
        //   CSI = flags ; mode u   set (mode 1 replace / 2 set bits / 3 clear bits)
        if (command == 'u') {
            if (privateMode) {
                sendReply(CSI + "?" + buffer.getKittyFlags() + "u");
            } else if (secondary) {
                buffer.pushKittyFlags(args.length > 0 ? args[0] : 0);
            } else if (kittyPop) {
                buffer.popKittyFlags();
            } else if (tertiary) {
                buffer.setKittyFlags(args.length > 0 ? args[0] : 0,
                                     args.length > 1 ? args[1] : 1);
            }
            return;
        }

        if (secondary) {
            if (command == 'c') {
                sendReply(CSI + ">0;0;0c");  // DA2: identify as a VT220-class terminal
            } else if (command == 'm' && args.length >= 1 && args[0] == 4) {
                // xterm modifyOtherKeys: CSI > 4 ; n m  (n = 0 off, 1 or 2 on).
                buffer.setModifyOtherKeys(args.length >= 2 ? args[1] : 0);
            }
            return;
        }
        if (tertiary || kittyPop) {
            return;  // these spaces are handled above when the final byte is 'u'
        }

        switch (command) {
            case 'A':  // Cursor Up
                buffer.cursorUp(args.length > 0 ? args[0] : 1);
                break;
            case 'B':  // Cursor Down
                buffer.cursorDown(args.length > 0 ? args[0] : 1);
                break;
            case 'C':  // Cursor Forward
                buffer.cursorForward(args.length > 0 ? args[0] : 1);
                break;
            case 'D':  // Cursor Back
                buffer.cursorBack(args.length > 0 ? args[0] : 1);
                break;
            case 'E':  // Cursor Next Line
                buffer.cursorNextLine(args.length > 0 ? args[0] : 1);
                break;
            case 'F':  // Cursor Previous Line
                buffer.cursorPreviousLine(args.length > 0 ? args[0] : 1);
                break;
            case 'G':  // Cursor Horizontal Absolute
                buffer.cursorColumn(args.length > 0 ? args[0] : 1);
                break;
            case 'H':  // Cursor Position
            case 'f':  // Horizontal Vertical Position
                int row = args.length > 0 ? args[0] : 1;
                int col = args.length > 1 ? args[1] : 1;
                buffer.cursorPosition(row, col);
                break;
            case 'J':  // Erase in Display
                buffer.eraseInDisplay(args.length > 0 ? args[0] : 0);
                break;
            case 'K':  // Erase in Line
                buffer.eraseInLine(args.length > 0 ? args[0] : 0);
                break;
            case 'L':  // Insert Lines
                buffer.insertLines(args.length > 0 ? args[0] : 1);
                break;
            case 'M':  // Delete Lines
                buffer.deleteLines(args.length > 0 ? args[0] : 1);
                break;
            case 'P':  // Delete Characters
                buffer.deleteChars(args.length > 0 ? args[0] : 1);
                break;
            case '@':  // Insert Characters
                buffer.insertChars(args.length > 0 ? args[0] : 1);
                break;
            case 'S':  // Scroll Up
                buffer.scrollUp(args.length > 0 ? args[0] : 1);
                break;
            case 'T':  // Scroll Down
                buffer.scrollDown(args.length > 0 ? args[0] : 1);
                break;
            case 'd':  // Line Position Absolute
                buffer.cursorRow(args.length > 0 ? args[0] : 1);
                break;
            case 'm':  // SGR - Select Graphic Rendition
                buffer.setSgr(args);
                break;
            case 'h':  // Set Mode
                if (privateMode) {
                    handlePrivateMode(args, true);
                }
                break;
            case 'l':  // Reset Mode
                if (privateMode) {
                    handlePrivateMode(args, false);
                }
                break;
            case 'r':  // Set Scrolling Region
                int top = args.length > 0 ? args[0] : 1;
                int bottom = args.length > 1 ? args[1] : buffer.getRows();
                buffer.setScrollRegion(top, bottom);
                break;
            case 'n':  // Device Status Report
                if (!privateMode) {
                    int q = args.length > 0 ? args[0] : 0;
                    if (q == 5) {
                        sendReply(CSI + "0n");  // 5n -> "terminal OK"
                    } else if (q == 6) {        // 6n -> cursor position report (1-based)
                        sendReply(CSI + (buffer.getCursorRow() + 1) + ";"
                                + (buffer.getCursorCol() + 1) + "R");
                    }
                }
                break;
            case 'c':  // Device Attributes (DA1)
                sendReply(CSI + "?62;22c");  // VT220 with ANSI colour
                break;
            case 's':  // Save Cursor Position
                buffer.saveCursor();
                break;
            case 'u':  // Restore Cursor Position
                buffer.restoreCursor();
                break;
            case 'X':  // Erase Characters
                buffer.eraseChars(args.length > 0 ? args[0] : 1);
                break;
            case 'b':  // REP — repeat the last graphic char
                buffer.repeatLastChar(args.length > 0 ? args[0] : 1);
                break;
            case 'g':  // TBC — tab clear (0 = at cursor, 3 = all)
                buffer.clearTabStop(args.length > 0 ? args[0] : 0);
                break;
            default:
                // log.trace("Unhandled CSI command: {} with params: {}", command, params);
                break;
        }
    }

    private void handlePrivateMode(int[] args, boolean set) {
        for (int mode : args) {
            switch (mode) {
                case 1:  // Application Cursor Keys
                    buffer.setApplicationCursorKeys(set);
                    break;
                case 7:  // Auto-wrap mode
                    buffer.setAutoWrap(set);
                    break;
                case 12:  // Cursor blinking
                    buffer.setCursorBlink(set);
                    break;
                case 25:  // Show/hide cursor
                    buffer.setCursorVisible(set);
                    break;
                case 1000:  // mouse: press/release tracking
                case 1002:  // mouse: button-event (drag) tracking
                case 1003:  // mouse: any-motion tracking
                    buffer.setMouseMode(mode, set);
                    break;
                case 1004:  // focus reporting
                    buffer.setFocusReporting(set);
                    break;
                case 1006:  // SGR mouse coordinate encoding
                    buffer.setMouseSgr(set);
                    break;
                case 9001:  // win32-input-mode — tracked now; emission is a later step
                    buffer.setWin32InputMode(set);
                    break;
                case 1049:  // Alternate screen buffer
                    buffer.setAlternateScreen(set);
                    break;
                case 2004:  // Bracketed paste mode
                    buffer.setBracketedPaste(set);
                    break;
                default:
                    // log.trace("Unhandled private mode: {} set={}", mode, set);
                    break;
            }
        }
    }

    private void executeOsc(String content) {
        // log.trace("OSC: '{}'", content);
        if (content == null || content.isEmpty()) return;

        // Parse OSC code and value
        int semicolon = content.indexOf(';');
        if (semicolon < 0) return;

        String codeStr = content.substring(0, semicolon);
        String value = content.substring(semicolon + 1);

        int code;
        try {
            code = Integer.parseInt(codeStr);
        } catch (NumberFormatException e) {
            return;
        }

        switch (code) {
            case 0:  // Set window title and icon name
            case 1:  // Set icon name
            case 2:  // Set window title
                if (onTitleChanged != null && !value.isEmpty()) {
                    onTitleChanged.accept(value);
                }
                break;

            case 7:  // Set working directory (file://host/path)
                if (onWorkingDirectoryChanged != null && !value.isEmpty()) {
                    // Parse file:// URL to extract path
                    String path = parseFileUrl(value);
                    if (path != null) {
                        onWorkingDirectoryChanged.accept(path);
                    }
                }
                break;

            case 52:  // Set clipboard: OSC 52 ; Pc ; <base64> (Pd "?" would be a query)
                if (onClipboardSet != null) {
                    int sep = value.indexOf(';');
                    String data = sep >= 0 ? value.substring(sep + 1) : value;
                    if (!data.isEmpty() && !data.equals("?")) {
                        try {
                            byte[] decoded = java.util.Base64.getDecoder().decode(data);
                            onClipboardSet.accept(new String(decoded, java.nio.charset.StandardCharsets.UTF_8));
                        } catch (IllegalArgumentException ignore) {
                            // malformed base64 — ignore
                        }
                    }
                }
                break;

            default:
                // log.trace("Unhandled OSC code: {}", code);
                break;
        }
    }

    /**
     * Parse a file:// URL and extract the path.
     * Format: file://hostname/path or file:///path
     */
    private String parseFileUrl(String url) {
        if (url == null) return null;

        // Handle file:// URLs
        if (url.startsWith("file://")) {
            String remainder = url.substring(7);

            // file:///C:/path (Windows, empty host)
            if (remainder.startsWith("/")) {
                String path = remainder.substring(1);
                // Convert /C:/path to C:/path for Windows
                if (path.length() >= 2 && path.charAt(1) == ':') {
                    return path;
                }
                // Unix path
                return "/" + path;
            }

            // file://hostname/path
            int slash = remainder.indexOf('/');
            if (slash > 0) {
                String path = remainder.substring(slash);
                // Windows: /C:/path -> C:/path
                if (path.length() >= 3 && path.charAt(0) == '/' && path.charAt(2) == ':') {
                    return path.substring(1);
                }
                return path;
            }
        }

        // Not a file:// URL, return as-is (might be just a path)
        return url;
    }

    /** Send a reply toward the child (no-op when no sink is wired). */
    private void sendReply(String s) {
        Consumer<String> r = reply;
        if (r != null) {
            r.accept(s);
        }
    }

    private int[] parseParams(String params) {
        if (params == null || params.isEmpty()) {
            return new int[0];
        }
        String[] parts = params.split(";");
        List<Integer> result = new ArrayList<>();
        for (String part : parts) {
            try {
                if (!part.isEmpty()) {
                    result.add(Integer.parseInt(part));
                } else {
                    result.add(0);  // Empty param defaults to 0
                }
            } catch (NumberFormatException e) {
                result.add(0);
            }
        }
        return result.stream().mapToInt(Integer::intValue).toArray();
    }
}
