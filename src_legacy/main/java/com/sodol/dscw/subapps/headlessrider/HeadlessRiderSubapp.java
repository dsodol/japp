package com.sodol.dscw.subapps.headlessrider;

import com.sodol.dscw.*;
import com.sodol.dscw.FrameId;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.settings2.SettingsCopier;
import com.sodol.dscw.subapps.headlessrider.engine.HeadlessRiderEngine;
import com.sodol.dscw.ui.IconCache;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Subapp managing HeadlessRiderFrame instances.
 *
 * Handles:
 * - Claude Code headless mode sessions
 * - Frames can exist without a project (user selects via combobox)
 * - Toolbar and menu integration
 *
 * Frame IDs use UUID for stable identity across sessions:
 * - Format: "com.sodol.dscw.subapps.headlessrider.HeadlessRiderSubapp:{uuid}"
 * - Project selection is state (saved separately), not part of frame ID
 *
 * Pinned frames are restored on restart via createFrameFromId().
 *
 * <h3>HTTP API</h3>
 * The engine can be controlled via HTTP when DSBaseApp is running.
 * The Debug API server (default port 9876) exposes endpoints at /hr/*.
 *
 * @see com.sodol.dscw.subapps.headlessrider.http.HeadlessRiderHttpEndpoint HTTP API
 * @see HeadlessRiderEngine Engine implementation
 */
public class HeadlessRiderSubapp implements Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Shared settings ID for subapp-wide configuration (not per-frame). */
    private static final String SHARED_ID = "HeadlessRiderSubapp:shared";

    // Project configuration store
    private final ProjectConfigStore projectStore;

    // Track all frames by ID
    private final Map<FrameId, HeadlessRiderFrame> framesById = new HashMap<>();

    // Dedicated frame for HTTP API (created lazily, never shown)
    private HeadlessRiderFrame apiFrame;

    // UI elements for disposal
    private Button toolbarButton;
    private MenuItem menuItem;

    // Session menu items (File → Session)
    private MenuItem sessionMenuItem;  // The CASCADE item
    private Menu sessionMenu;          // The submenu
    private MenuItem newSessionItem;
    private MenuItem closeSessionItem;
    private MenuItem clearPreviousItem;
    private MenuItem deleteAllItem;

    // Currently active frame (for Session menu operations)
    private HeadlessRiderFrame activeFrame;

    // Settings
    private HeadlessRiderSubappSettings subappSettings;

    protected final App app;

    public App getApp() {
        return app;
    }

    public HeadlessRiderSubapp(App app) {
        this.app = app;
        projectStore = new ProjectConfigStore(this.getApp());

        // Cleanup old sessions on startup (7 days)
        HeadlessRiderSessionStore sessionStore = new HeadlessRiderSessionStore(this.getApp());
        sessionStore.cleanup(7);
    }

    @Override
    public void initSubapp() {
        subappSettings = AppSettings2.load(new HeadlessRiderSubappSettings());

        createToolbarButton();
        createMenuItem();
        createSessionMenu();
        log.debug("HeadlessRiderSubapp initialized");
    }

    /**
     * Create the toolbar button.
     */
    private void createToolbarButton() {
        Composite section = this.getApp().getToolbar().getSection(0);
        toolbarButton = new Button(section, SWT.PUSH | SWT.FLAT);

        // Load icon from cache
        Image icon = this.getApp().getIconCache().get(IconCache.HEADLESS_RIDER, 16);
        if (icon != null) {
            toolbarButton.setImage(icon);
        } else {
            toolbarButton.setText("HR");
        }
        toolbarButton.setToolTipText("Headless Rider - Claude Code Client (Ctrl+Shift+H)");
        toolbarButton.addListener(SWT.Selection, e -> createNewFrame());
        this.getApp().getToolbar().layout(true);
        log.debug("Added HeadlessRider button to toolbar");
    }

    /**
     * Create the menu item (File → New → Headless Rider).
     */
    private void createMenuItem() {
        Menu newMenu = this.getApp().getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Headless Rider\tCtrl+Shift+H");
        menuItem.setAccelerator(SWT.CTRL | SWT.SHIFT | 'H');
        menuItem.addListener(SWT.Selection, e -> createNewFrame());
        log.debug("Added HeadlessRider menu item");
    }

    /**
     * Create the HR Session menu (top-level, after File).
     * Items are disabled by default, enabled when a HeadlessRider frame is active.
     */
    private void createSessionMenu() {
        Menu menuBar = this.getApp().getMenu().getMenuBar();

        // Create top-level CASCADE menu item after File (index 1)
        sessionMenuItem = new MenuItem(menuBar, SWT.CASCADE, 1);
        sessionMenuItem.setText("HR Session");

        // Create submenu
        sessionMenu = new Menu(this.getApp().getShell(), SWT.DROP_DOWN);
        sessionMenuItem.setMenu(sessionMenu);

        // New Session
        newSessionItem = new MenuItem(sessionMenu, SWT.PUSH);
        newSessionItem.setText("New Session");
        newSessionItem.addListener(SWT.Selection, e -> {
            if (activeFrame != null) activeFrame.newSession();
        });

        // Close Session
        closeSessionItem = new MenuItem(sessionMenu, SWT.PUSH);
        closeSessionItem.setText("Close Session");
        closeSessionItem.addListener(SWT.Selection, e -> {
            if (activeFrame != null) activeFrame.closeSession();
        });

        // Separator
        new MenuItem(sessionMenu, SWT.SEPARATOR);

        // Clear Previous Sessions
        clearPreviousItem = new MenuItem(sessionMenu, SWT.PUSH);
        clearPreviousItem.setText("Clear Previous Sessions");
        clearPreviousItem.addListener(SWT.Selection, e -> {
            if (activeFrame != null) {
                MessageBox confirm = new MessageBox(this.getApp().getShell(), SWT.ICON_QUESTION | SWT.YES | SWT.NO);
                confirm.setText("Clear Previous Sessions?");
                confirm.setMessage("This will remove all previous session history. Continue?");
                if (confirm.open() == SWT.YES) {
                    activeFrame.closeAllPrevious();
                }
            }
        });

        // Delete All Session Data
        deleteAllItem = new MenuItem(sessionMenu, SWT.PUSH);
        deleteAllItem.setText("Delete All Session Data");
        deleteAllItem.addListener(SWT.Selection, e -> {
            if (activeFrame != null) {
                MessageBox confirm = new MessageBox(this.getApp().getShell(), SWT.ICON_WARNING | SWT.YES | SWT.NO);
                confirm.setText("Delete Sessions?");
                confirm.setMessage("This will delete all session history for this frame. Continue?");
                if (confirm.open() == SWT.YES) {
                    activeFrame.deleteAllSessions();
                }
            }
        });

        // Start disabled (no active frame yet)
        updateSessionMenuState();

        log.debug("Added Session menu to File menu");
    }

    /**
     * Enable/disable Session menu items based on active frame.
     */
    private void updateSessionMenuState() {
        boolean enabled = activeFrame != null;
        if (newSessionItem != null && !newSessionItem.isDisposed()) {
            newSessionItem.setEnabled(enabled);
        }
        if (closeSessionItem != null && !closeSessionItem.isDisposed()) {
            closeSessionItem.setEnabled(enabled);
        }
        if (clearPreviousItem != null && !clearPreviousItem.isDisposed()) {
            clearPreviousItem.setEnabled(enabled);
        }
        if (deleteAllItem != null && !deleteAllItem.isDisposed()) {
            deleteAllItem.setEnabled(enabled);
        }
    }

    /**
     * Set the currently active HeadlessRider frame.
     * Called from HeadlessRiderFrame.onActivated().
     */
    public void setActiveFrame(HeadlessRiderFrame frame) {
        this.activeFrame = frame;
        updateSessionMenuState();
        log.trace("Active frame set: {}", frame != null ? frame.getId() : "null");
    }

    /**
     * Clear active frame if it matches the given frame.
     * Called from HeadlessRiderFrame.onDeactivated().
     */
    public void clearActiveFrameIfThis(HeadlessRiderFrame frame) {
        if (this.activeFrame == frame) {
            this.activeFrame = null;
            updateSessionMenuState();
            log.trace("Active frame cleared");
        }
    }

    // =========================================================================
    // Frame Creation
    // =========================================================================

    /**
     * Create a new frame.
     * User will select project via the combobox in the frame.
     */
    public HeadlessRiderFrame createNewFrame() {
        FrameManager fm = this.getApp().getFrameManager();
        PanelName defaultPanel = getDefaultPanel();

        // Generate UUID-based ID for stable identity across sessions
        FrameId frameId = FrameId.of(HeadlessRiderSubapp.class, HeadlessRiderFrame.class, UUID.randomUUID().toString());

        // Create frame
        HeadlessRiderFrame frame = new HeadlessRiderFrame(this);
        frame.setFrameId(frameId);
        fm.register(frame);

        // Track
        framesById.put(frameId, frame);

        // Route to panel
        fm.route(frameId, defaultPanel);

        log.info("Created new HeadlessRider frame: {}", frameId);
        return frame;
    }

    /**
     * Get the project configuration store.
     */
    public ProjectConfigStore getProjectStore() {
        return projectStore;
    }

    /**
     * Get the configured default panel for new instances.
     */
    public PanelName getDefaultPanel() {
        return PanelName.valueOf(subappSettings.getDefaultPanel());
    }

    // =========================================================================
    // Frame ID Utilities
    // =========================================================================

    /**
     * Check if a frame ID belongs to this subapp.
     */
    public static boolean isOurFrameId(FrameId frameId) {
        return frameId != null && frameId.getSubappClass() == HeadlessRiderSubapp.class;
    }

    // =========================================================================
    // Frame Factory (for Subapp interface)
    // =========================================================================

    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        if (!isOurFrameId(frameId)) {
            log.warn("Invalid frame ID: {}", frameId);
            return null;
        }

        FrameManager fm = this.getApp().getFrameManager();

        // Create frame with the saved ID
        HeadlessRiderFrame frame = new HeadlessRiderFrame(this);
        frame.setFrameId(frameId);
        fm.register(frame);

        // Track
        framesById.put(frameId, frame);

        // Restore project selection from settings
        HeadlessRiderFrameSettings frameSettings = new HeadlessRiderFrameSettings();
        frameSettings.setInstanceId(frameId.getSuffix());
        AppSettings2.load(frameSettings);
        String projectId = frameSettings.getSelectedProject();
        if (projectId != null && !projectId.isEmpty()) {
            projectStore.getById(projectId).ifPresent(frame::selectProject);
        }

        log.info("Restored HeadlessRider frame: {}", frameId);
        return frame;
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        return framesById.get(frameId);
    }

    /**
     * Get or create the dedicated API frame for HTTP API usage.
     * This frame is never shown in the UI but provides thread ownership.
     */
    public HeadlessRiderFrame getOrCreateApiFrame() {
        if (apiFrame == null || apiFrame.isDisposed()) {
            FrameManager fm = this.getApp().getFrameManager();
            FrameId frameId = FrameId.of(HeadlessRiderSubapp.class, HeadlessRiderFrame.class, "http-api");

            apiFrame = new HeadlessRiderFrame(this);
            apiFrame.setFrameId(frameId);
            fm.register(apiFrame);
            // Not routing to panel - stays hidden

            log.info("Created HTTP API frame: {}", frameId);
        }
        return apiFrame;
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof HeadlessRiderFrame hrf) {
            FrameId frameId = hrf.getId();
            framesById.remove(frameId);

            // Delete session data for unpinned frames
            if (!hrf.isPinned()) {
                HeadlessRiderSessionStore sessionStore = new HeadlessRiderSessionStore(this.getApp());
                sessionStore.deleteAll(frameId.toString());  // toString for storage key
                log.debug("Deleted session data for unpinned frame: {}", frameId);
            }

            log.debug("Closed HeadlessRider frame: {}", frameId);
        }
    }

    // =========================================================================
    // Policies
    // =========================================================================

    @Override
    public int getCleanupAgeDays() {
        return 7;  // Keep session data for 7 days
    }

    // =========================================================================
    // Options UI
    // =========================================================================

    @Override
    public DS_Settings getOptionsSettings() {
        return subappSettings;
    }

    @Override
    public void updateSettings(DS_Settings workCopy) {
        if (workCopy instanceof HeadlessRiderSubappSettings incoming) {
            SettingsCopier.copy(subappSettings, incoming);
            AppSettings2.save(subappSettings);
            notifyFontChanged();
            log.debug("HeadlessRiderSubapp settings updated from dialog");
        }
    }

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        HeadlessRiderSubappSettings settings = (HeadlessRiderSubappSettings) workCopy;
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(2, false));

        // Default panel selection
        Label label = new Label(page, SWT.NONE);
        label.setText("Default panel:");

        Combo panelCombo = new Combo(page, SWT.DROP_DOWN | SWT.READ_ONLY);
        panelCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        PanelName[] panels = {PanelName.CENTER_LEFT, PanelName.CENTER_RIGHT};
        String currentPanel = settings.getDefaultPanel();
        int selectedIdx = 0;

        for (int i = 0; i < panels.length; i++) {
            panelCombo.add(panels[i].name());
            if (panels[i].name().equals(currentPanel)) selectedIdx = i;
        }
        panelCombo.select(selectedIdx);
        panelCombo.addListener(SWT.Selection, e -> {
            int idx = panelCombo.getSelectionIndex();
            if (idx >= 0 && idx < panels.length) {
                settings.setDefaultPanel(panels[idx].name());
            }
        });

        // Font section (spans 2 columns)
        Group fontGroup = new Group(page, SWT.NONE);
        fontGroup.setText("Chat Font");
        fontGroup.setLayout(new GridLayout(2, false));
        GridData fontGroupGd = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        fontGroupGd.verticalIndent = 10;
        fontGroup.setLayoutData(fontGroupGd);

        Label fontLabel = new Label(fontGroup, SWT.NONE);
        fontLabel.setText("Font:");

        Button fontButton = new Button(fontGroup, SWT.PUSH);
        fontButton.setLayoutData(new GridData(200, SWT.DEFAULT));
        updateFontButtonText(fontButton, settings.getFontFamily(), settings.getFontSize(),
                settings.isFontBold(), settings.isFontItalic());

        fontButton.addListener(SWT.Selection, e -> {
            FontDialog fontDialog = new FontDialog(parent.getShell());
            fontDialog.setText("Select Chat Font");

            int style = SWT.NORMAL;
            if (settings.isFontBold()) style |= SWT.BOLD;
            if (settings.isFontItalic()) style |= SWT.ITALIC;
            FontData[] fontData = new FontData[]{new FontData(settings.getFontFamily(), settings.getFontSize(), style)};
            fontDialog.setFontList(fontData);

            FontData result = fontDialog.open();
            if (result != null) {
                settings.setFontFamily(result.getName());
                settings.setFontSize(result.getHeight());
                settings.setFontBold((result.getStyle() & SWT.BOLD) != 0);
                settings.setFontItalic((result.getStyle() & SWT.ITALIC) != 0);
                updateFontButtonText(fontButton, settings.getFontFamily(), settings.getFontSize(),
                        settings.isFontBold(), settings.isFontItalic());

                log.debug("HeadlessRider font changed to: {} {}{}{}", settings.getFontFamily(), settings.getFontSize(),
                        settings.isFontBold() ? " Bold" : "", settings.isFontItalic() ? " Italic" : "");
            }
        });

        return page;
    }

    /**
     * Update font button text to show current font settings.
     */
    private void updateFontButtonText(Button button, String family, int size, boolean bold, boolean italic) {
        StringBuilder sb = new StringBuilder();
        sb.append(family).append(" ").append(size);
        if (bold) sb.append(" Bold");
        if (italic) sb.append(" Italic");
        button.setText(sb.toString());
    }

    /**
     * Notify all open HeadlessRiderFrames that the font has changed.
     */
    private void notifyFontChanged() {
        for (HeadlessRiderFrame frame : framesById.values()) {
            frame.reloadFont();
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
        return "Headless Rider";
    }

    // =========================================================================
    // Settings
    // =========================================================================

    public HeadlessRiderSubappSettings getSubappSettings() {
        return subappSettings;
    }

    @Override
    public void saveSubapp() {
        if (subappSettings != null) {
            AppSettings2.save(subappSettings);
        }
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void stopSubapp() {
        log.debug("Stopping HeadlessRiderSubapp");

        // Clear active frame reference
        activeFrame = null;

        // Close all open frames
        for (HeadlessRiderFrame frame : new ArrayList<>(framesById.values())) {
            this.getApp().getFrameManager().removeFrame(frame);
        }
        framesById.clear();

        // Dispose toolbar button
        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            this.getApp().getToolbar().layout(true);
        }

        // Dispose menu item (File → New → Headless Rider)
        if (menuItem != null && !menuItem.isDisposed()) {
            menuItem.dispose();
            menuItem = null;
        }

        // Dispose Session menu (File → Session)
        if (sessionMenuItem != null && !sessionMenuItem.isDisposed()) {
            sessionMenuItem.dispose();
            sessionMenuItem = null;
        }
        if (sessionMenu != null && !sessionMenu.isDisposed()) {
            sessionMenu.dispose();
            sessionMenu = null;
        }
        newSessionItem = null;
        closeSessionItem = null;
        clearPreviousItem = null;
        deleteAllItem = null;

        log.info("HeadlessRiderSubapp disposed");
    }
}
