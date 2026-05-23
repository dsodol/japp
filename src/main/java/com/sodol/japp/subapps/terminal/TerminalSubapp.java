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
import java.util.HashMap;
import java.util.Map;

/**
 * Step 1: minimal terminal subapp.
 *
 * Adds a toolbar button and File -> New menu item that create a TerminalFrame.
 * No settings, no persistence, no ConPTY yet.
 */
public class TerminalSubapp extends Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Map<Integer, TerminalFrame> openFrames = new HashMap<>();
    private int nextInstanceNumber = 1;

    private ToolbarButton toolbarButton;
    private MenuItem menuItem;

    public TerminalSubapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        toolbarButton = getApp().getToolbar().getSubappsSection().addButton(
                ">_", "New Terminal", this::createNew);
        Menu newMenu = getApp().getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Terminal");
        menuItem.addListener(SWT.Selection, e -> createNew());
        log.debug("TerminalSubapp initialized (step 1)");
    }

    public TerminalFrame createNew() {
        int n = nextInstanceNumber++;
        TerminalFrame frame = new TerminalFrame(this, n);
        frame.createContent();
        openFrames.put(n, frame);
        getApp().route(frame, frame.getDefaultPanel());
        log.info("Created Terminal #{}", n);
        return frame;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof TerminalFrame tf) {
            openFrames.remove(tf.getInstanceNumber());
        }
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
        for (TerminalFrame frame : new ArrayList<>(openFrames.values())) {
            getApp().removeFrame(frame);
        }
        openFrames.clear();

        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            getApp().getToolbar().layout(true);
        }
        if (menuItem != null && !menuItem.isDisposed()) {
            menuItem.dispose();
            menuItem = null;
        }
        log.info("TerminalSubapp disposed (step 1)");
    }
}
