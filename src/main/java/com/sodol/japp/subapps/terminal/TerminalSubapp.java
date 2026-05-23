package com.sodol.japp.subapps.terminal;

import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.ui.ToolbarButton;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/**
 * Terminal subapp. Provides:
 * <ul>
 *   <li><b>Terminal</b> — a tab running cmd.exe ({@link TerminalFrame});</li>
 *   <li><b>Claude</b> — a tab running {@code claude} ({@link ClaudeTerminalFrame}),
 *       demonstrating reuse of {@link TerminalControl} with a custom command.</li>
 * </ul>
 * Each gets a toolbar button and a File → New menu item. Instances share one
 * numbering sequence.
 */
public class TerminalSubapp extends Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Set<ContentFrame> openFrames = new HashSet<>();
    private int nextInstanceNumber = 1;

    private ToolbarButton terminalButton;
    private ToolbarButton claudeButton;
    private MenuItem terminalMenuItem;
    private MenuItem claudeMenuItem;

    public TerminalSubapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        terminalButton = getApp().getToolbar().getSubappsSection().addButton(
                ">_", "New Terminal (cmd)", this::createTerminal);
        claudeButton = getApp().getToolbar().getSubappsSection().addButton(
                "✶", "New Claude terminal", this::createClaude);

        Menu newMenu = getApp().getMenu().getNewMenu();
        terminalMenuItem = new MenuItem(newMenu, SWT.PUSH);
        terminalMenuItem.setText("&Terminal");
        terminalMenuItem.addListener(SWT.Selection, e -> createTerminal());
        claudeMenuItem = new MenuItem(newMenu, SWT.PUSH);
        claudeMenuItem.setText("&Claude");
        claudeMenuItem.addListener(SWT.Selection, e -> createClaude());

        log.debug("TerminalSubapp initialized");
    }

    public TerminalFrame createTerminal() {
        int n = nextInstanceNumber++;
        TerminalFrame frame = new TerminalFrame(this, n);
        frame.createContent();
        openFrames.add(frame);
        getApp().route(frame, frame.getDefaultPanel());
        log.info("Created Terminal #{}", n);
        return frame;
    }

    public ClaudeTerminalFrame createClaude() {
        int n = nextInstanceNumber++;
        ClaudeTerminalFrame frame = new ClaudeTerminalFrame(this, n);
        frame.createContent();
        openFrames.add(frame);
        getApp().route(frame, frame.getDefaultPanel());
        log.info("Created Claude #{}", n);
        return frame;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        openFrames.remove(frame);
    }

    @Override
    public boolean canCreateNew() {
        return true;
    }

    @Override
    public String getMenuLabel() {
        return "Terminal";
    }

    @Override
    public void stopSubapp() {
        for (ContentFrame frame : new ArrayList<>(openFrames)) {
            getApp().removeFrame(frame);
        }
        openFrames.clear();

        disposeButton(terminalButton);
        disposeButton(claudeButton);
        terminalButton = null;
        claudeButton = null;
        getApp().getToolbar().layout(true);

        disposeMenuItem(terminalMenuItem);
        disposeMenuItem(claudeMenuItem);
        terminalMenuItem = null;
        claudeMenuItem = null;

        log.info("TerminalSubapp disposed");
    }

    private static void disposeButton(ToolbarButton b) {
        if (b != null && !b.isDisposed()) {
            b.dispose();
        }
    }

    private static void disposeMenuItem(MenuItem m) {
        if (m != null && !m.isDisposed()) {
            m.dispose();
        }
    }
}
