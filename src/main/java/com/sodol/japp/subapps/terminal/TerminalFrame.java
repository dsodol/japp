package com.sodol.japp.subapps.terminal;

import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.FrameStateTransition;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;
import org.eclipse.swt.layout.FillLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * A terminal tab running {@code cmd.exe}.
 *
 * Thin host around the reusable {@link TerminalControl}: this frame only owns
 * tab identity (title, panel, instance number) and lifecycle; the engine,
 * rendering, input, font and resize all live in the control. Always runs cmd —
 * other commands get their own frame type (see {@link ClaudeTerminalFrame}).
 */
public class TerminalFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final int instanceNumber;
    private TerminalControl terminal;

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
        terminal = new TerminalControl(this, getApp(), "cmd.exe");
        terminal.start();
    }

    @Override
    public void onFrameStateChanged(FrameStateTransition t) {
        if (t.becameVisible() && terminal != null && !terminal.isDisposed()) {
            terminal.focusTerminal();
        }
    }

    @Override
    public void onAppConfigChanged() {
        if (terminal != null && !terminal.isDisposed()) {
            terminal.onAppConfigChanged();
        }
    }

    @Override
    public void handleCloseRequest() {
        log.debug("TerminalFrame #{} close requested", instanceNumber);
        if (terminal != null) {
            terminal.stop();
        }
        super.handleCloseRequest();
    }
}
