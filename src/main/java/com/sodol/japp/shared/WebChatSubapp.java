package com.sodol.japp.shared;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.IconCache;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.ToolbarButton;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Base for subapps managing {@link WebChatFrame} instances.
 *
 * <p>Handles multiple browser instances, auto-numbered naming ("Claude #1", "#2"), toolbar and
 * menu integration, the configurable default panel, and restoration of pinned frames on restart.
 *
 * <p>All instances of one site share a login, because {@link WebChatFrame#getUserDataDir()} is
 * per-site rather than per-frame.
 */
public abstract class WebChatSubapp extends Subapp implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final Map<String, WebChatFrame> openFrames = new HashMap<>();
    protected int nextDisplayNumber = 1;

    // UI elements for disposal
    private ToolbarButton toolbarButton;
    private MenuItem menuItem;

    // Settings (embedded via ORM)
    @DS_ORM protected boolean createAtStartup = false;
    @DS_ORM protected PanelName defaultPanel = PanelName.CENTER_LEFT;
    @DS_ORM protected String sendKeyMode = "Ctrl+Enter";

    protected WebChatSubapp(App app) {
        super(app);
    }

    // =========================================================================
    // Site hooks
    // =========================================================================

    /** Construct a frame owned by this subapp. Do not call createContent(); the caller does. */
    protected abstract WebChatFrame createFrameInstance();

    /** The concrete frame class, used to match persistence records on restore. */
    protected abstract Class<? extends WebChatFrame> getFrameClass();

    /** Short name for the toolbar button, menu item and logs, e.g. "Claude". */
    protected abstract String getSiteLabel();

    /** Toolbar and menu icon. */
    protected abstract IconCache.IconDef getIconDef();

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void initSubapp() {
        loadCfg();

        createToolbarButton();
        createMenuItem();

        if (createAtStartup) {
            createNew();
        }

        log.debug("{} subapp initialized", getSiteLabel());
    }

    private void createToolbarButton() {
        Image icon = app.getIconCache().get(getIconDef());
        String tooltip = "New " + getSiteLabel();
        if (icon != null) {
            toolbarButton = app.getToolbar().getSubappsSection().addButton(icon, tooltip, this::createNew);
        } else {
            toolbarButton = app.getToolbar().getSubappsSection().addButton(
                    getSiteLabel().substring(0, 1), tooltip, this::createNew);
        }
        log.debug("Added {} button to toolbar", getSiteLabel());
    }

    /**
     * Create the menu item (File -> New -> &lt;site&gt;).
     */
    private void createMenuItem() {
        Menu newMenu = app.getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&" + getSiteLabel());
        menuItem.addListener(SWT.Selection, e -> createNew());
        log.debug("Added {} menu item", getSiteLabel());
    }

    // =========================================================================
    // Instance Creation
    // =========================================================================

    /**
     * Create a new instance.
     * Called from toolbar button and File -> New -> &lt;site&gt; menu.
     */
    public WebChatFrame createNew() {
        String uuid = UUID.randomUUID().toString();
        int displayNum = nextDisplayNumber++;

        WebChatFrame frame = createFrameInstance();
        frame.setFrameUuid(uuid);
        frame.setDisplayNumber(displayNum);
        frame.createContent();

        openFrames.put(uuid, frame);
        app.route(frame, defaultPanel);

        log.info("Created {} #{} (uuid={}) in panel {}", getSiteLabel(), displayNum, uuid, defaultPanel);
        return frame;
    }

    /**
     * Open a frame showing {@code url}. If a frame is already navigated to that exact URL,
     * activate it instead of opening a duplicate; otherwise create a new frame and navigate it
     * there.
     */
    public WebChatFrame openAtUrl(String url) {
        for (WebChatFrame f : openFrames.values()) {
            if (url.equals(f.getCurrentUrl())) {
                app.activate(f);
                return f;
            }
        }
        WebChatFrame frame = createNew();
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
        if (!frameClassName.equals(getFrameClass().getName())) {
            return null;
        }

        String uuid = suffix.has("frameUuid") ? suffix.get("frameUuid").asText() : null;
        if (uuid == null) {
            uuid = UUID.randomUUID().toString();
        }

        // Check if already open
        WebChatFrame existing = openFrames.get(uuid);
        if (existing != null) {
            return existing;
        }

        int displayNum = nextDisplayNumber++;

        WebChatFrame frame = createFrameInstance();
        frame.setFrameUuid(uuid);
        frame.setDisplayNumber(displayNum);
        frame.loadFromNode(suffix, null);
        frame.createContent();

        openFrames.put(uuid, frame);

        log.info("Restored {} #{} (uuid={})", getSiteLabel(), displayNum, uuid);
        return frame;
    }

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof WebChatFrame cf) {
            openFrames.remove(cf.getFrameUuid());
            log.debug("Closed {} #{} (uuid={})", getSiteLabel(), cf.getDisplayNumber(), cf.getFrameUuid());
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
        log.debug("{} subapp settings updated from dialog", getSiteLabel());
    }

    /**
     * Notify all open frames that the send key mode has changed.
     */
    private void notifySendKeyChanged(String mode) {
        for (WebChatFrame frame : openFrames.values()) {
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
        return getSiteLabel();
    }

    // =========================================================================
    // Shutdown
    // =========================================================================

    @Override
    public void saveSubapp() {
        saveCfg();
    }

    @Override
    public void stopSubapp() {
        log.debug("Stopping {} subapp", getSiteLabel());

        // Close all open frames
        for (WebChatFrame frame : new ArrayList<>(openFrames.values())) {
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

        log.info("{} subapp disposed", getSiteLabel());
    }
}
