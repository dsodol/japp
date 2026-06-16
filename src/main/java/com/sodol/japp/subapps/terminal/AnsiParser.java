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

    // Callbacks for OSC commands
    private Consumer<String> onWorkingDirectoryChanged;
    private Consumer<String> onTitleChanged;

    private enum State {
        GROUND,      // Normal text
        ESCAPE,      // Just saw ESC
        CSI,         // Control Sequence Introducer (ESC [)
        OSC,         // Operating System Command (ESC ])
        OSC_STRING   // Reading OSC string content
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
                    buffer.putChar(c);
                }
                break;

            case ESCAPE:
                if (c == '[') {
                    state = State.CSI;
                    escapeBuffer.setLength(0);
                } else if (c == ']') {
                    state = State.OSC;
                    escapeBuffer.setLength(0);
                } else if (c == '(' || c == ')') {
                    // Character set designation - ignore next char
                    state = State.GROUND;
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
                } else if (c == '=') {
                    // Application keypad mode - ignore
                    state = State.GROUND;
                } else if (c == '>') {
                    // Normal keypad mode - ignore
                    state = State.GROUND;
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

    private void executeCsi(String params, char command) {
        // log.trace("CSI: params='{}', command='{}'", params, command);

        // Check for private mode prefix
        boolean privateMode = params.startsWith("?");
        if (privateMode) {
            params = params.substring(1);
        }

        // Parse parameters
        int[] args = parseParams(params);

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
                // We don't respond to these
                break;
            case 'c':  // Device Attributes
                // We don't respond to these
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
                case 1000:  // Mouse tracking
                case 1002:  // Button event mouse tracking
                case 1003:  // Any event mouse tracking
                case 1004:  // Focus tracking
                case 1006:  // SGR mouse mode
                case 9001:  // Win32 input mode
                    // Ignore mouse/focus modes for now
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
