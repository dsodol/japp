package com.sodol.japp.subapps.terminal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Headless terminal engine: a real terminal with NO UI dependency.
 *
 * <p>Owns the full live pipeline — spawns a shell via Windows ConPTY, runs a
 * reader thread that pumps the shell's output through {@link AnsiParser} into a
 * {@link TerminalBuffer}, and lets callers send input with {@link #write}.
 * There are no SWT / rendering imports here, so this can be driven and asserted
 * against from a plain CLI utility (see {@code TestTerminalEngine}).</p>
 *
 * <p>Threading: the reader thread mutates the buffer; all buffer access (here
 * and by callers) is synchronized on the buffer instance. A caller that wants
 * to react to new output registers {@link #setOnUpdate(Runnable)} — it is
 * invoked (on the reader thread) after each chunk is parsed.</p>
 */
public class TerminalEngine {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static final String DEFAULT_SHELL = "cmd.exe";
    public static final int DEFAULT_COLS = 120;
    public static final int DEFAULT_ROWS = 30;

    private final TerminalBuffer buffer;
    private final AnsiParser parser;

    private ConPty conPty;
    private Thread readerThread;
    private volatile boolean running = false;

    private volatile Runnable onUpdate;
    private volatile java.util.function.Consumer<String> onTitleChanged;
    private volatile java.util.function.Consumer<String> onClipboardSet;
    private volatile String currentWorkingDirectory;

    public TerminalEngine() {
        this(DEFAULT_COLS, DEFAULT_ROWS);
    }

    public TerminalEngine(int cols, int rows) {
        this.buffer = new TerminalBuffer(cols, rows);
        this.parser = new AnsiParser(buffer);
        this.parser.setOnWorkingDirectoryChanged(this::handleWorkingDirectoryChanged);
        this.parser.setOnTitleChanged(this::handleTitleChanged);
        this.parser.setReply(this::sendReply);
        this.parser.setOnClipboardSet(this::handleClipboardSet);
        log.debug("TerminalEngine created: {}x{}", cols, rows);
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    public void start() {
        start(DEFAULT_SHELL);
    }

    public void start(String shell) {
        start(shell, buffer.getCols(), buffer.getRows());
    }

    public void start(String shell, java.nio.file.Path workingDir) {
        start(shell, workingDir, null);
    }

    public void start(String shell, java.nio.file.Path workingDir, Map<String, String> envOverride) {
        start(shell, buffer.getCols(), buffer.getRows(), workingDir, envOverride);
    }

    public synchronized void start(String shell, int cols, int rows) {
        start(shell, cols, rows, null);
    }

    public synchronized void start(String shell, int cols, int rows, java.nio.file.Path workingDir) {
        start(shell, cols, rows, workingDir, null);
    }

    public synchronized void start(String shell, int cols, int rows, java.nio.file.Path workingDir,
                                   Map<String, String> envOverride) {
        if (running || conPty != null) {
            log.debug("start(): already running, stopping first");
            stop();
        }

        synchronized (buffer) {
            buffer.resize(cols, rows);
            buffer.clear();
        }

        try {
            conPty = new ConPty();
            conPty.start(shell, (short) cols, (short) rows, workingDir, envOverride);
            running = true;

            readerThread = new Thread(this::readLoop, "TerminalEngine-Reader");
            readerThread.setDaemon(true);
            readerThread.start();

            log.info("TerminalEngine started: shell={}, {}x{}, workingDir={}", shell, cols, rows, workingDir);
        } catch (ConPty.ConPtyException e) {
            log.error("Failed to start terminal engine", e);
            synchronized (buffer) {
                parser.process("\r\n*** Failed to start terminal: " + e.getMessage() + " ***\r\n");
            }
            fireUpdate();
        }
    }

    public synchronized void stop() {
        log.debug("stop(): running={}, conPty={}", running, conPty);
        running = false;

        if (conPty != null) {
            conPty.close();
            conPty = null;
        }

        if (readerThread != null) {
            try {
                readerThread.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (readerThread.isAlive()) {
                log.warn("Reader thread did not exit in time; interrupting");
                readerThread.interrupt();
            }
            readerThread = null;
        }

        log.info("TerminalEngine stopped");
    }

    public boolean isRunning() {
        return running;
    }

    // =========================================================================
    // Input
    // =========================================================================

    public void write(String text) {
        if (conPty != null && running) {
            log.trace("write {} chars: {}", text.length(), debugString(text));
            conPty.write(text);
        } else {
            log.trace("write ignored (not running): {}", debugString(text));
        }
    }

    public void write(byte[] data) {
        if (conPty != null && running) {
            log.trace("write {} bytes", data.length);
            conPty.write(data);
        }
    }

    /**
     * Reply sink for the parser: device-query/handshake responses (e.g. the
     * cursor-position report answering CSI 6n) are written back to the child's
     * input. Called on the reader thread, from inside parser.process().
     */
    private void sendReply(String s) {
        if (conPty != null && running) {
            log.trace("reply {} chars: {}", s.length(), debugString(s));
            conPty.write(s);
        }
    }

    // =========================================================================
    // Resize
    // =========================================================================

    public synchronized void resize(int cols, int rows) {
        if (cols < 1 || rows < 1) return;
        synchronized (buffer) {
            buffer.resize(cols, rows);
        }
        if (conPty != null && running) {
            conPty.resize((short) cols, (short) rows);
        }
        log.debug("Resized to {}x{}", cols, rows);
        fireUpdate();
    }

    // =========================================================================
    // State access
    // =========================================================================

    /**
     * The terminal buffer. Synchronize on the returned instance before reading
     * if a consistent snapshot across multiple calls is required.
     */
    public TerminalBuffer getBuffer() {
        return buffer;
    }

    public void setTheme(TerminalTheme theme) {
        synchronized (buffer) {
            buffer.setTheme(theme);
        }
        fireUpdate();
    }

    public String getCurrentWorkingDirectory() {
        return currentWorkingDirectory;
    }

    public void setOnUpdate(Runnable onUpdate) {
        this.onUpdate = onUpdate;
    }

    /** Called (on the reader thread) when the shell sets its window title (OSC). */
    public void setOnTitleChanged(java.util.function.Consumer<String> onTitleChanged) {
        this.onTitleChanged = onTitleChanged;
    }

    /** Called (on the reader thread) when the app writes the clipboard via OSC 52. */
    public void setOnClipboardSet(java.util.function.Consumer<String> onClipboardSet) {
        this.onClipboardSet = onClipboardSet;
    }

    private void handleClipboardSet(String text) {
        java.util.function.Consumer<String> cb = onClipboardSet;
        if (cb != null) {
            cb.accept(text);
        }
    }

    /**
     * Render the current buffer (scrollback + screen) to an array of lines, one
     * String per buffer line, trailing spaces trimmed. For tests and dumps.
     */
    public String[] snapshotLines() {
        synchronized (buffer) {
            int total = buffer.getTotalLines();
            String[] out = new String[total];
            for (int i = 0; i < total; i++) {
                TerminalLine line = buffer.getLine(i);
                out[i] = line == null ? "" : trimRight(new String(line.getChars()));
            }
            return out;
        }
    }

    /**
     * The full buffer contents as one newline-joined string. For tests.
     */
    public String snapshotText() {
        return String.join("\n", snapshotLines());
    }

    // =========================================================================
    // Reader loop
    // =========================================================================

    private void readLoop() {
        byte[] buf = new byte[4096];

        // Stateful UTF-8 decode. A multibyte sequence (CJK, emoji) can straddle a
        // read boundary; decoding each 4 KB chunk independently would corrupt the
        // split char to U+FFFD. Instead the decoder leaves the incomplete trailing
        // bytes in 'in', which compact() carries into the next read. (The AnsiParser
        // is already stream-safe across process() calls; only the byte->char step
        // was not.) 'in' needs room for the <=3 carried bytes plus a full read.
        java.nio.charset.CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPLACE)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPLACE);
        java.nio.ByteBuffer in = java.nio.ByteBuffer.allocate(buf.length + 8);
        java.nio.CharBuffer out = java.nio.CharBuffer.allocate(buf.length + 8);
        log.debug("Reader thread started");

        while (running && conPty != null) {
            int n;
            try {
                n = conPty.read(buf);
            } catch (Exception e) {
                if (running) log.error("Error reading from PTY", e);
                break;
            }

            if (n < 0) {
                log.info("PTY read returned {} (process exited)", n);
                processOutput("\r\n*** Process exited ***\r\n");
                break;
            }
            if (n > 0) {
                in.put(buf, 0, n);
                in.flip();
                out.clear();
                decoder.decode(in, out, false);  // endOfInput=false: keep partial tail
                out.flip();
                in.compact();                    // retain undecoded trailing bytes
                if (out.hasRemaining()) {
                    String output = out.toString();
                    log.trace("read {} bytes -> {} chars: {}", n, output.length(), debugString(output));
                    processOutput(output);
                }
            }
        }

        log.debug("Reader thread exiting");
        running = false;
    }

    private void processOutput(String output) {
        synchronized (buffer) {
            parser.process(output);
        }
        fireUpdate();
    }

    private void fireUpdate() {
        Runnable cb = onUpdate;
        if (cb != null) {
            cb.run();
        }
    }

    private void handleWorkingDirectoryChanged(String path) {
        log.debug("CWD changed: {}", path);
        this.currentWorkingDirectory = path;
    }

    private void handleTitleChanged(String title) {
        // log.debug("Shell set title: {}", title);
        java.util.function.Consumer<String> cb = onTitleChanged;
        if (cb != null) {
            cb.accept(title);
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private static String trimRight(String s) {
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == ' ') end--;
        return s.substring(0, end);
    }

    /** Escape control chars for readable TRACE logging of I/O. */
    private static String debugString(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\r' -> sb.append("\\r");
                case '\n' -> sb.append("\\n");
                case '\t' -> sb.append("\\t");
                case '' -> sb.append("\\e");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\x%02x", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.toString();
    }
}
