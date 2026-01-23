package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.App;
import com.sodol.japp.core.DSPanel;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.debug_api.DebugApiUtils;
import com.sodol.japp.debug_api.DebugCursor;
import com.sodol.japp.debug_api.MenuWalker;
import com.sodol.japp.debug_api.MouseHelpers;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Robot;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Shows live cursor position and control hierarchy.
 * Polls every 200ms when tab is active.
 */
public class CursorInfoFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final int POLL_MS = 200;

    private StyledText text;
    private Button debugCursorToggle;
    private boolean polling;
    private final DebugApiUtils debugApiUtils = new DebugApiUtils();

    public CursorInfoFrame(Subapp owner) {
        super(owner);
        createContent();
    }

    @Override
    public String getTitle() {
        return "Cursor Info";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_RIGHT;
    }

    @Override
    public void createContent() {
        setLayout(new GridLayout(1, false));

        // Button panel
        Composite buttonPanel = new Composite(this, SWT.NONE);
        buttonPanel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        buttonPanel.setLayout(new GridLayout(3, false));

        Button moveToFileBtn = new Button(buttonPanel, SWT.PUSH);
        moveToFileBtn.setText("Move to File Menu");
        moveToFileBtn.addListener(SWT.Selection, e -> moveMouseToFileMenu());

        debugCursorToggle = new Button(buttonPanel, SWT.CHECK);
        debugCursorToggle.setText("Debug Cursor");
        debugCursorToggle.addListener(SWT.Selection, e -> toggleDebugCursor());

        // Text area
        text = new StyledText(this, SWT.MULTI | SWT.V_SCROLL | SWT.H_SCROLL | SWT.READ_ONLY);
        text.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        text.setCaret(null);
        Font font = new Font(getDisplay(), getApp().getAppFontDataCfg().toFontData());
        text.setFont(font);
        text.setText("Waiting for activation...");
        log.debug("CursorInfoFrame created");

        // Start polling immediately since frame is created when needed
        startPolling();
    }

    /**
     * Move mouse to the center of the File menu item using Debug API.
     */
    private void moveMouseToFileMenu() {
        Shell shell = getApp().getShell();
        Menu menuBar = shell.getMenuBar();
        if (menuBar == null) {
            log.warn("No menu bar found");
            return;
        }

        // Use MenuWalker to get menu item bounds (returns physical coords)
        List<Map<String, Object>> menuItems = new ArrayList<>();
        MenuWalker.walkMenuBar(shell, menuBar, menuItems);

        // Find the File menu item
        for (Map<String, Object> item : menuItems) {
            String itemText = (String) item.get("text");
            if ("File".equals(itemText)) {
                int x = (int) item.get("x");
                int y = (int) item.get("y");
                int w = (int) item.get("width");
                int h = (int) item.get("height");

                // Calculate center
                int centerX = x + w / 2;
                int centerY = y + h / 2;

                log.info("Moving to File menu at ({}, {})", centerX, centerY);

                // Move mouse using MouseHelpers (runs in background thread)
                App app = getApp();
                Thread moveThread = new Thread(() -> {
                    try {
                        Robot robot = MouseHelpers.getRobot();
                        if (robot != null) {
                            MouseHelpers.animateTo(app, robot, centerX, centerY);
                        }
                    } catch (Exception ex) {
                        log.error("Failed to move mouse", ex);
                    }
                }, "MouseMove");
                moveThread.setDaemon(true);
                moveThread.start();
                return;
            }
        }
        log.warn("File menu item not found");
    }

    /**
     * Toggle the debug cursor overlay on/off.
     */
    private void toggleDebugCursor() {
        DebugCursor debugCursor = getApp().getDebugCursor();
        if (debugCursor == null) {
            log.warn("Debug cursor not available");
            return;
        }

        if (debugCursorToggle.getSelection()) {
            log.info("Activating debug cursor via UI toggle");
            debugCursor.activate(getDisplay());
        } else {
            log.info("Deactivating debug cursor via UI toggle");
            debugCursor.deactivate();
        }
    }

    @Override
    protected void moveTo(DSPanel newPanel) {
        super.moveTo(newPanel);
        if (newPanel.getName() == PanelName.STAGING) {
            stopPolling();
        } else {
            startPolling();
        }
    }

    private void startPolling() {
        if (polling) return;
        polling = true;
        log.debug("Polling started");
        poll();
    }

    private void stopPolling() {
        polling = false;
        log.debug("Polling stopped");
    }

    private void poll() {
        if (isDisposed() || !polling) return;
        try {
            updateDisplay();
        } catch (Exception e) {
            log.error("updateDisplay failed", e);
            if (text != null && !text.isDisposed()) {
                text.setText("ERROR: " + e.getMessage());
            }
        }
        getDisplay().timerExec(POLL_MS, this::poll);
    }

    private void updateDisplay() {
        if (text == null || text.isDisposed()) return;

        Map<String, Object> info;
        try {
            info = debugApiUtils.getControlAtCursorWithPath(getApp());
        } catch (Exception e) {
            text.setText("DebugApiUtils error: " + e.getMessage());
            return;
        }

        if (info == null) {
            text.setText("(no data from DebugApiUtils)");
            return;
        }

        // Sync debug cursor toggle button state
        DebugCursor debugCursor = getApp().getDebugCursor();
        if (debugCursor != null && debugCursorToggle != null && !debugCursorToggle.isDisposed()) {
            boolean isActive = debugCursor.isActive();
            if (debugCursorToggle.getSelection() != isActive) {
                debugCursorToggle.setSelection(isActive);
            }
        }

        StringBuilder sb = new StringBuilder();

        int cursorX = (int) info.get("cursorX");
        int cursorY = (int) info.get("cursorY");
        double dpiX = (double) info.get("dpiScaleX");
        double dpiY = (double) info.get("dpiScaleY");

        // Debug cursor status
        sb.append(String.format("Debug Cursor: %s%n", debugCursor != null && debugCursor.isActive() ? "ON" : "OFF"));
        sb.append(String.format("Cursor: [%d, %d]%n", cursorX, cursorY));
        sb.append(String.format("DPI: %.1f x %.1f%n", dpiX, dpiY));

        @SuppressWarnings("unchecked")
        Map<String, Object> shellBounds = (Map<String, Object>) info.get("shellBounds");
        sb.append(String.format("Window: [%d,%d %dx%d]%n",
            shellBounds.get("x"), shellBounds.get("y"),
            shellBounds.get("width"), shellBounds.get("height")));

        boolean isDialog = (boolean) info.get("isDialog");
        if (isDialog) {
            String title = (String) info.get("activeWindowTitle");
            @SuppressWarnings("unchecked")
            Map<String, Object> dialogBounds = (Map<String, Object>) info.get("activeWindowBounds");
            sb.append(String.format("Dialog: \"%s\" [%d,%d %dx%d]%n",
                title,
                dialogBounds.get("x"), dialogBounds.get("y"),
                dialogBounds.get("width"), dialogBounds.get("height")));
        }

        sb.append("\n");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> path = (List<Map<String, Object>>) info.get("path");

        if (path == null || path.isEmpty()) {
            sb.append("(cursor outside window)");
        } else {
            sb.append("Path:\n");
            for (int i = 0; i < path.size(); i++) {
                Map<String, Object> node = path.get(i);
                String type = (String) node.get("type");
                String nodeText = (String) node.get("text");
                int x = (int) node.get("x");
                int y = (int) node.get("y");
                int w = (int) node.get("width");
                int h = (int) node.get("height");

                if (i > 0) {
                    sb.append("  ".repeat(i - 1));
                    sb.append("↳ ");
                }

                sb.append(type);
                if (nodeText != null && !nodeText.isEmpty()) {
                    String display = nodeText.length() > 25 ? nodeText.substring(0, 22) + "..." : nodeText;
                    sb.append(" \"").append(display).append("\"");
                }
                sb.append(String.format("  [%d,%d %dx%d]%n", x, y, w, h));
            }
        }

        text.setText(sb.toString());
    }
}
