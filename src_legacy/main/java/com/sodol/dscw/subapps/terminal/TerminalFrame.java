package com.sodol.dscw.subapps.terminal;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.ui.TerminalWidget;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/**
 * Terminal emulator ContentFrame.
 * Extends TerminalWidget and uses the default layout (toolbar + canvas).
 * Only adds instance tracking, ID, title, and close handling.
 */
public class TerminalFrame extends TerminalWidget {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private TerminalFrameSettings settings;
    private int instanceNumber;
    private String currentWorkingDirectory;

    public TerminalFrame(Subapp owner) {
        super(owner);
    }

    public int getInstanceNumber() {
        return instanceNumber;
    }

    public void setInstanceNumber(int instanceNumber) {
        this.instanceNumber = instanceNumber;
    }

    @Override
    public FrameId getId() {
        return FrameId.of(TerminalSubapp.class, TerminalFrame.class, String.valueOf(instanceNumber));
    }

    @Override
    public String getTitle() {
        if (currentWorkingDirectory != null && !currentWorkingDirectory.isEmpty()) {
            String dir = abbreviatePath(currentWorkingDirectory);
            return "Terminal #" + instanceNumber + " - " + dir;
        }
        return "Terminal #" + instanceNumber;
    }

    private String abbreviatePath(String path) {
        if (path == null || path.isEmpty()) return "";

        path = path.replace('\\', '/');
        if (path.endsWith("/") && path.length() > 1) {
            path = path.substring(0, path.length() - 1);
        }

        int lastSlash = path.lastIndexOf('/');
        if (lastSlash >= 0 && lastSlash < path.length() - 1) {
            return path.substring(lastSlash + 1);
        }

        return path;
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void saveInnerUISettings() {
        AppSettings2.save(settings);
    }

    @Override
    public void createContent() {
        settings = new TerminalFrameSettings();
        settings.setInstanceId(String.valueOf(instanceNumber));
        AppSettings2.load(settings);

        if (getChildren().length > 0) {
            log.warn("createContent() called but content already exists for Terminal #{}", instanceNumber);
            return;
        }

        log.info("Creating TerminalFrame #{} content", instanceNumber);

        // Use default layout from TerminalWidget
        super.createContent();

        // Start the terminal
        start("cmd.exe");
    }

    /**
     * Track working directory changes for tab title.
     */
    @Override
    protected void handleWorkingDirectoryChanged(String path) {
        super.handleWorkingDirectoryChanged(path);
        this.currentWorkingDirectory = path;

        Display display = getDisplay();
        if (display != null && !display.isDisposed()) {
            display.asyncExec(() -> {
                if (!isDisposed()) {
                    updateTabText();
                }
            });
        }
    }

    public String getCurrentWorkingDirectory() {
        return currentWorkingDirectory;
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (newState == FrameState.ROUTED_VISIBLE) {
            log.debug("TerminalFrame #{} activated", instanceNumber);
            activate();
            layout(true, true);
        }
        // Nothing special on deactivation
    }

    @Override
    public void handleCloseRequest() {
        log.debug("TerminalFrame #{} close requested", instanceNumber);

        stop();

        SubappManager sm = this.getApp().getSubappManager();
        if (sm != null) {
            Subapp subapp = sm.getSubapp(TerminalSubapp.class);
            if (subapp != null) {
                subapp.onFrameClosed(this);
            }
        }

        dispose();
    }

    @Override
    public boolean acceptsSnippets() {
        return true;
    }

    @Override
    public void insertSnippet(String snippet) {
        if (isRunning()) {
            write(snippet);
        }
    }
}
