package com.sodol.japp.subapps.claude;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.ToolbarButton;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Subapp managing ClaudeFrame instances.
 *
 * Handles:
 * - Multiple Claude.ai browser instances
 * - Auto-numbered naming (Claude #1, #2, etc.)
 * - Toolbar and menu integration for creating new instances
 * - Configurable default panel for new instances
 * - Restoration of pinned frames on restart (empty browser, user logs in again)
 *
 * All instances share the same Claude.ai login (shared WebView2 data dir).
 */
public class ClaudeSubapp extends Subapp implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Map<String, ClaudeFrame> openFrames = new HashMap<>();
    private int nextDisplayNumber = 1;

    // UI elements for disposal
    private ToolbarButton toolbarButton;
    private MenuItem menuItem;

    // Settings (embedded via ORM)
    @DS_ORM protected boolean createAtStartup = false;
    @DS_ORM protected PanelName defaultPanel = PanelName.CENTER_LEFT;
    @DS_ORM protected String sendKeyMode = "Ctrl+Enter";

    public ClaudeSubapp(App app) {
        super(app);
    }

    @Override
    public void initSubapp() {
        loadCfg();

        createToolbarButton();
        createMenuItem();

        if (createAtStartup) {
            createNew();
        }

        log.debug("ClaudeSubapp initialized");
    }

    /**
     * Create the Claude toolbar button.
     */
    private void createToolbarButton() {
        Image sparkIcon = app.getIconCache().get(IconCache.SPARK);
        if (sparkIcon != null) {
            toolbarButton = app.getToolbar().getSubappsSection().addButton(
                    sparkIcon,
                    "New Claude",
                    this::createNew
            );
        } else {
            toolbarButton = app.getToolbar().getSubappsSection().addButton(
                    "C",
                    "New Claude",
                    this::createNew
            );
        }
        log.debug("Added Claude button to toolbar");
    }

    /**
     * Create the Claude menu item (File -> New -> Claude).
     */
    private void createMenuItem() {
        Menu newMenu = app.getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Claude");
        menuItem.addListener(SWT.Selection, e -> createNew());
        log.debug("Added Claude menu item");
    }

    // =========================================================================
    // Instance Creation
    // =========================================================================

    /**
     * Create a new Claude instance.
     * Called from toolbar button and File -> New -> Claude menu.
     */
    public ClaudeFrame createNew() {
        String uuid = UUID.randomUUID().toString();
        int displayNum = nextDisplayNumber++;

        ClaudeFrame frame = new ClaudeFrame(this);
        frame.setFrameUuid(uuid);
        frame.setDisplayNumber(displayNum);
        frame.createContent();

        openFrames.put(uuid, frame);
        app.route(frame, defaultPanel);

        log.info("Created Claude #{} (uuid={}) in panel {}", displayNum, uuid, defaultPanel);
        return frame;
    }

    /**
     * Open a Claude frame showing {@code url}. If a frame is already navigated to that exact
     * URL, activate it instead of opening a duplicate; otherwise create a new frame and
     * navigate it there.
     */
    public ClaudeFrame openAtUrl(String url) {
        for (ClaudeFrame f : openFrames.values()) {
            if (url.equals(f.getCurrentUrl())) {
                app.activate(f);
                return f;
            }
        }
        ClaudeFrame frame = createNew();
        frame.navigateTo(url);
        return frame;
    }

    /**
     * Get the configured default panel for new instances.
     */
    public PanelName getDefaultPanel() {
        return defaultPanel;
    }

    /**
     * Get the send key mode setting.
     */
    public String getSendKeyMode() {
        return sendKeyMode;
    }

    // =========================================================================
    // Frame Factory (for Subapp interface)
    // =========================================================================

    @Override
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        if (!frameClassName.equals(ClaudeFrame.class.getName())) {
            return null;
        }

        String uuid = suffix.has("frameUuid") ? suffix.get("frameUuid").asText() : null;
        if (uuid == null) {
            uuid = UUID.randomUUID().toString();
        }

        // Check if already open
        ClaudeFrame existing = openFrames.get(uuid);
        if (existing != null) {
            return existing;
        }

        int displayNum = nextDisplayNumber++;

        ClaudeFrame frame = new ClaudeFrame(this);
        frame.setFrameUuid(uuid);
        frame.setDisplayNumber(displayNum);
        frame.loadFromNode(suffix, null);
        frame.createContent();

        openFrames.put(uuid, frame);

        log.info("Restored Claude #{} (uuid={})", displayNum, uuid);
        return frame;
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof ClaudeFrame cf) {
            openFrames.remove(cf.getFrameUuid());
            log.debug("Closed Claude #{} (uuid={})", cf.getDisplayNumber(), cf.getFrameUuid());
        }
    }

    // =========================================================================
    // Options UI
    // =========================================================================

    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        // Use auto-generated UI for our @DS_ORM fields
        return CfgEditUtils.generateUIFromCfg(parent, getOptionsDlgTabName(), this);
    }

    @Override
    public void onOptionsDlgApply(CfgUI cfgUI) {
        String oldSendKeyMode = sendKeyMode;
        cfgUI.apply();

        // Apply runtime changes
        if (!oldSendKeyMode.equals(sendKeyMode)) {
            notifySendKeyChanged(sendKeyMode);
        }

        saveCfg();
        log.debug("ClaudeSubapp settings updated from dialog");
    }

    /**
     * Notify all open ClaudeFrames that the send key mode has changed.
     */
    private void notifySendKeyChanged(String mode) {
        for (ClaudeFrame frame : openFrames.values()) {
            frame.setSendKeyMode(mode);
        }
    }

    // =========================================================================
    // Menu Integration
    // =========================================================================

    @Override
    public boolean canCreateNew() {
        return true;
    }

    @Override
    public String getMenuLabel() {
        return "Claude";
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void saveSubapp() {
        saveCfg();
    }

    @Override
    public void stopSubapp() {
        log.debug("Stopping ClaudeSubapp");

        // Close all open frames
        for (ClaudeFrame frame : new ArrayList<>(openFrames.values())) {
            app.removeFrame(frame);
        }
        openFrames.clear();

        // Dispose toolbar button
        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            app.getToolbar().layout(true);
        }

        // Dispose menu item
        if (menuItem != null && !menuItem.isDisposed()) {
            menuItem.dispose();
            menuItem = null;
        }

        log.info("ClaudeSubapp disposed");
    }
}
