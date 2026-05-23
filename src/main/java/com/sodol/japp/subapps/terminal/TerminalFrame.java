package com.sodol.japp.subapps.terminal;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.FontDataCfg;
import com.sodol.japp.core.FrameStateTransition;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.FontStyle;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Terminal frame: hosts a {@link TerminalCanvas} that renders a
 * {@link TerminalEngine}'s live buffer.
 *
 * The engine (ConPTY + reader + parser + buffer) is UI-free; this frame wires it
 * to the canvas: engine output → onUpdate → async canvas redraw, and canvas
 * resize → engine/PTY resize.
 */
public class TerminalFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final int instanceNumber;
    private TerminalEngine engine;
    private TerminalCanvas canvas;

    public TerminalFrame(Subapp owner, int instanceNumber) {
        super(owner);
        this.instanceNumber = instanceNumber;
    }

    @Override
    public String getTitle() {
        return "Terminal #" + instanceNumber;
    }

    public int getInstanceNumber() {
        return instanceNumber;
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        log.info("Creating TerminalFrame #{} content", instanceNumber);
        setLayout(new FillLayout());

        engine = new TerminalEngine();

        // Canvas uses the app's monospaced font (points) + DPI scale, renders the
        // engine's buffer, and sends keystrokes back to the engine.
        canvas = new TerminalCanvas(this, engine, monospacedFontStyle(),
                getApp().getDpiScaleX(), getApp().getDpiScaleY());

        // Engine output (reader thread) -> repaint on the SWT thread.
        engine.setOnUpdate(this::redrawAsync);

        // Match the PTY/buffer size to the visible canvas area.
        canvas.addListener(SWT.Resize, e -> syncEngineSize());

        // Start the shell. First Resize will correct the size to the actual area.
        engine.start("cmd.exe");
    }

    private void redrawAsync() {
        Display display = getDisplay();
        if (display == null || display.isDisposed()) return;
        display.asyncExec(() -> {
            if (canvas != null && !canvas.isDisposed()) {
                canvas.redraw();
            }
        });
    }

    private void syncEngineSize() {
        if (engine == null || canvas == null || canvas.isDisposed()) return;
        int cols = canvas.columnsForWidth();
        int rows = canvas.rowsForHeight();
        engine.resize(cols, rows);
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        // When the terminal becomes visible, give the canvas keyboard focus so
        // the user can type immediately without clicking first.
        if (t.becameVisible() && canvas != null && !canvas.isDisposed()) {
            canvas.setFocus();
        }
    }

    @Override
    public void handleCloseRequest() {
        log.debug("TerminalFrame #{} close requested", instanceNumber);
        if (engine != null) {
            engine.stop();
        }
        // Notifies the owning subapp (onFrameClosed) and removes/disposes the frame.
        super.handleCloseRequest();
    }

    /**
     * Read the app's current default monospaced font as a FontStyle.
     * Single source of truth for both initial creation and config-change updates.
     */
    private FontStyle monospacedFontStyle() {
        FontDataCfg fontCfg = getApp().getDefaultMonospacedFontDataCfg();
        return new FontStyle(fontCfg.getName(), fontCfg.getHeight());
    }

    /**
     * Called when app configuration changes (e.g. user edits the default
     * monospaced font in Options). Re-read the font, update the canvas, and
     * re-sync the engine size (cell metrics changed).
     */
    @Override
    public void onAppConfigChanged() {
        if (canvas != null && !canvas.isDisposed()) {
            canvas.setFontStyle(monospacedFontStyle());
            syncEngineSize();
        }
    }
}
