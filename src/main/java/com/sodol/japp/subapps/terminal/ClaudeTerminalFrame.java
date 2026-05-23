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
 * A terminal tab running {@code claude} (Claude Code).
 *
 * Demonstrates reusing {@link TerminalControl} with a non-cmd command. Identical
 * to {@link TerminalFrame} except for the command and the tab title; all the
 * terminal machinery is shared via the control.
 */
public class ClaudeTerminalFrame extends ContentFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final int instanceNumber;
    private TerminalControl terminal;

    public ClaudeTerminalFrame(Subapp owner, int instanceNumber) {
        super(owner);
        this.instanceNumber = instanceNumber;
    }

    @Override
    public String getTitle() {
        return "Claude #" + instanceNumber;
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
        log.info("Creating ClaudeTerminalFrame #{} content", instanceNumber);
        setLayout(new FillLayout());
        terminal = new TerminalControl(this, getApp(), "claude");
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
        log.debug("ClaudeTerminalFrame #{} close requested", instanceNumber);
        if (terminal != null) {
            terminal.stop();
        }
        super.handleCloseRequest();
    }
}
