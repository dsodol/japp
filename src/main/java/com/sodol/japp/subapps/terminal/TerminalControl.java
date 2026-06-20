package com.sodol.japp.subapps.terminal;

import com.sodol.japp.core.App;
import com.sodol.japp.core.FontDataCfg;
import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Reusable terminal control: a self-contained SWT Composite that runs a command
 * in a Windows ConPTY and renders it.
 *
 * <p>This is the unit of reuse — any frame (or other composite) can embed a
 * terminal by dropping a {@code TerminalControl} into its layout and passing the
 * command to run. It owns the full stack for one terminal: a UI-free
 * {@link TerminalEngine} (ConPTY + reader + parser + buffer) and a
 * {@link TerminalCanvas} that renders the engine's buffer and sends input back.</p>
 *
 * <p>Responsibilities handled here so embedders don't repeat them:
 * <ul>
 *   <li>monospaced font from the app config + DPI scale, with live updates;</li>
 *   <li>engine output → repaint on the SWT thread;</li>
 *   <li>canvas resize → engine/PTY resize;</li>
 *   <li>stopping the engine on dispose.</li>
 * </ul>
 *
 * <p>Embedders should: call {@link #onAppConfigChanged()} when app config
 * changes, {@link #focusTerminal()} when the host becomes visible, and may set a
 * {@link #setOnTitleChanged(Consumer) title callback}. The control starts the
 * command in {@link #start()} (call after the control is laid out).</p>
 */
public class TerminalControl extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final App app;
    private final String command;
    private final Path workingDir;
    private final Map<String, String> envOverride;
    private final TerminalEngine engine;
    private final TerminalCanvas canvas;

    private Consumer<String> onTitleChanged;
    private Runnable onOutput;

    /**
     * @param parent  parent composite
     * @param app     the application (for font config + DPI scale)
     * @param command the command to run (e.g. "cmd.exe", "claude")
     */
    public TerminalControl(Composite parent, App app, String command) {
        this(parent, app, command, null);
    }

    /**
     * @param parent     parent composite
     * @param app        the application (for font config + DPI scale)
     * @param command    the command to run (e.g. "cmd.exe", "claude")
     * @param workingDir working directory for the command (null = inherit from parent)
     */
    public TerminalControl(Composite parent, App app, String command, Path workingDir) {
        this(parent, app, command, workingDir, null);
    }

    /**
     * @param envOverride extra environment variables for the spawned command,
     *                    merged over the inherited environment, or null to inherit
     *                    the parent environment unchanged.
     */
    public TerminalControl(Composite parent, App app, String command, Path workingDir,
                           Map<String, String> envOverride) {
        super(parent, SWT.NONE);
        this.app = app;
        this.command = command;
        this.workingDir = workingDir;
        this.envOverride = envOverride;

        setLayout(new FillLayout());

        engine = new TerminalEngine();
        canvas = new TerminalCanvas(this, engine, monospacedFontStyle(),
                app.getDpiScaleX(), app.getDpiScaleY());

        // Engine output (reader thread) -> repaint on the SWT thread, then notify the observer.
        engine.setOnUpdate(this::onEngineUpdate);
        // Reflect the shell's title (OSC) to an optional embedder callback.
        engine.setOnTitleChanged(this::handleTitleChanged);
        // OSC 52: let the app put text on the system clipboard.
        engine.setOnClipboardSet(this::handleClipboardSet);
        // Match the PTY/buffer size to the visible canvas area.
        canvas.addListener(SWT.Resize, e -> syncEngineSize());

        addDisposeListener(e -> engine.stop());
    }

    /**
     * Start the command. Call once after the control has been added to its
     * parent (the first canvas resize corrects the PTY size to the real area).
     */
    public void start() {
        log.info("TerminalControl starting command: {} (workingDir={})", command, workingDir);
        engine.start(command, workingDir, envOverride);
    }

    /** Give the terminal canvas keyboard focus. */
    public void focusTerminal() {
        if (canvas != null && !canvas.isDisposed()) {
            canvas.setFocus();
        }
    }

    public boolean isRunning() {
        return engine.isRunning();
    }

    public void stop() {
        engine.stop();
    }

    /** Underlying engine — for embedders that need direct access (write, theme). */
    public TerminalEngine getEngine() {
        return engine;
    }

    /**
     * Re-read the app's monospaced font and apply it (call when app config
     * changes). Also re-syncs the PTY size since cell metrics may have changed.
     */
    public void onAppConfigChanged() {
        if (canvas != null && !canvas.isDisposed()) {
            canvas.setFontStyle(monospacedFontStyle());
            syncEngineSize();
        }
    }

    /**
     * Called when the shell sets its window title (OSC 0/2). The host frame can
     * use this to update its tab text.
     */
    public void setOnTitleChanged(Consumer<String> callback) {
        this.onTitleChanged = callback;
    }

    /**
     * Set an observer notified (on the reader thread) after each chunk of terminal output is
     * parsed — e.g. to scan the buffer and auto-respond to a known prompt.
     */
    public void setOnOutput(Runnable onOutput) {
        this.onOutput = onOutput;
    }

    /** Set an observer notified when the user types into the terminal. */
    public void setOnUserInput(Runnable onUserInput) {
        if (canvas != null) canvas.setOnUserInput(onUserInput);
    }

    // =========================================================================
    // Internals
    // =========================================================================

    private void handleTitleChanged(String title) {
        Consumer<String> cb = onTitleChanged;
        if (cb == null) return;
        Display display = getDisplay();
        if (display == null || display.isDisposed()) return;
        display.asyncExec(() -> {
            if (!isDisposed()) {
                cb.accept(title);
            }
        });
    }

    /** OSC 52: place the app-provided text on the system clipboard (on the UI thread). */
    private void handleClipboardSet(String text) {
        if (text == null || text.isEmpty()) return;
        Display display = getDisplay();
        if (display == null || display.isDisposed()) return;
        display.asyncExec(() -> {
            if (isDisposed()) return;
            org.eclipse.swt.dnd.Clipboard clip = new org.eclipse.swt.dnd.Clipboard(getDisplay());
            try {
                clip.setContents(new Object[]{text},
                        new org.eclipse.swt.dnd.Transfer[]{org.eclipse.swt.dnd.TextTransfer.getInstance()});
            } finally {
                clip.dispose();
            }
        });
    }

    private void onEngineUpdate() {
        redrawAsync();
        Runnable cb = onOutput;
        if (cb != null) cb.run();
    }

    private void redrawAsync() {
        Display display = getDisplay();
        if (display == null || display.isDisposed()) return;
        display.asyncExec(() -> {
            if (!canvas.isDisposed()) {
                canvas.redraw();
            }
        });
    }

    private void syncEngineSize() {
        if (canvas == null || canvas.isDisposed()) return;
        engine.resize(canvas.columnsForWidth(), canvas.rowsForHeight());
    }

    private FontStyle monospacedFontStyle() {
        FontDataCfg fontCfg = app.getDefaultMonospacedFontDataCfg();
        return new FontStyle(fontCfg.getName(), fontCfg.getHeight());
    }
}
