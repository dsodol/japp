package com.sodol.dscw.subapps.claude;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.settings2.SettingsCopier;
import com.sodol.dscw.ui.IconCache;
import org.eclipse.swt.SWT;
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
public class ClaudeSubapp implements Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static final String ID = "com.sodol.ds_base_app.ClaudeFrame";
    /** Shared settings ID for subapp-wide configuration (not per-frame). */
    private static final String SHARED_ID = "ClaudeSubapp:shared";

    protected final App app;

    @Override
    public App getApp() {
        return app;
    }

    private final Map<FrameId, ClaudeFrame> openFrames = new HashMap<>();
    private int nextDisplayNumber = 1;

    // UI elements for disposal
    private Button toolbarButton;
    private MenuItem menuItem;

    // Settings
    private ClaudeSubappSettings subappSettings;

    public ClaudeSubapp(App app) {
        this.app = app;
    }

    @Override
    public void initSubapp() {
        subappSettings = AppSettings2.load(new ClaudeSubappSettings());

        createToolbarButton();
        createMenuItem();

        if (shouldCreateAtStartup()) {
            createNew();
        }

        log.debug("ClaudeSubapp initialized");
    }

    /**
     * Create the Claude toolbar button.
     */
    private void createToolbarButton() {
        Composite section = this.getApp().getToolbar().getSection(0);
        toolbarButton = new Button(section, SWT.PUSH | SWT.FLAT);

        // Load spark icon (scale 0.5 = half size, 32px → 16px)
        Image sparkIcon = this.getApp().getIconCache().get(IconCache.SPARK);
        if (sparkIcon != null) {
            toolbarButton.setImage(sparkIcon);
        } else {
            toolbarButton.setText("✦");
        }
        toolbarButton.setToolTipText("New Claude (Ctrl+Shift+C)");
        toolbarButton.addListener(SWT.Selection, e -> createNew());
        this.getApp().getToolbar().layout(true);
        log.debug("Added Claude button to toolbar");
    }

    /**
     * Create the Claude menu item (File → New → Claude).
     */
    private void createMenuItem() {
        Menu newMenu = this.getApp().getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Claude\tCtrl+Shift+C");
        menuItem.setAccelerator(SWT.CTRL | SWT.SHIFT | 'C');
        menuItem.addListener(SWT.Selection, e -> createNew());
        log.debug("Added Claude menu item");
    }

    // =========================================================================
    // Instance Creation
    // =========================================================================

    /**
     * Create a new Claude instance.
     * Called from toolbar button and File → New → Claude menu.
     */
    public ClaudeFrame createNew() {
        FrameManager fm = this.getApp().getFrameManager();
        String uuid = UUID.randomUUID().toString();
        int displayNum = nextDisplayNumber++;
        PanelName defaultPanel = getDefaultPanel();

        ClaudeFrame frame = new ClaudeFrame(this);
        frame.setFrameUuid(uuid);
        frame.setDisplayNumber(displayNum);
        frame.setDefaultPanel(defaultPanel);
        fm.register(frame);

        openFrames.put(frame.getId(), frame);
        fm.route(frame.getId(), defaultPanel);

        log.info("Created Claude #{} (uuid={}) in panel {}", displayNum, uuid, defaultPanel);
        return frame;
    }

    /**
     * Get the configured default panel for new instances.
     */
    public PanelName getDefaultPanel() {
        return subappSettings != null ? subappSettings.getDefaultPanel() : PanelName.CENTER_LEFT;
    }

    /**
     * Whether to create a Claude instance at startup.
     * Default: false (user creates on demand).
     */
    public boolean shouldCreateAtStartup() {
        return subappSettings != null && subappSettings.isCreateAtStartup();
    }

    // =========================================================================
    // Frame Factory (for Subapp interface)
    // =========================================================================

    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        String uuid = frameId.getSuffix();
        int displayNum = nextDisplayNumber++;
        PanelName defaultPanel = getDefaultPanel();

        ClaudeFrame frame = new ClaudeFrame(this);
        frame.setFrameUuid(uuid);
        frame.setDisplayNumber(displayNum);
        frame.setDefaultPanel(defaultPanel);

        this.getApp().getFrameManager().register(frame);
        openFrames.put(frameId, frame);
        log.info("Restored Claude #{} (uuid={})", displayNum, uuid);
        return frame;
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        return openFrames.get(frameId);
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
    // Policies
    // =========================================================================

    @Override
    public int getCleanupAgeDays() {
        return 30;  // Persist pinned frame settings for 30 days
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
        if (workCopy instanceof ClaudeSubappSettings incoming) {
            String oldSendKeyMode = subappSettings.getSendKeyMode();
            SettingsCopier.copy(subappSettings, incoming);

            // Apply runtime changes
            if (!oldSendKeyMode.equals(subappSettings.getSendKeyMode())) {
                notifySendKeyChanged(subappSettings.getSendKeyMode());
            }

            AppSettings2.save(subappSettings);
            log.debug("ClaudeSubapp settings updated from dialog");
        }
    }

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        ClaudeSubappSettings settings = (ClaudeSubappSettings) workCopy;
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(2, false));

        // Create at startup checkbox
        Button startupCheckbox = new Button(page, SWT.CHECK);
        startupCheckbox.setText("Create Claude instance at startup");
        startupCheckbox.setSelection(settings.isCreateAtStartup());
        GridData checkboxGd = new GridData(SWT.LEFT, SWT.CENTER, false, false, 2, 1);
        startupCheckbox.setLayoutData(checkboxGd);
        startupCheckbox.addListener(SWT.Selection, e -> settings.setCreateAtStartup(startupCheckbox.getSelection()));

        // Default panel selection
        Label panelLabel = new Label(page, SWT.NONE);
        panelLabel.setText("Default panel for new instances:");

        Combo panelCombo = new Combo(page, SWT.DROP_DOWN | SWT.READ_ONLY);
        panelCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        PanelName[] panels = {
                PanelName.CENTER_LEFT,
                PanelName.CENTER_RIGHT,
                PanelName.BOTTOM
        };

        PanelName currentDefault = settings.getDefaultPanel();
        int selectedIndex = 0;

        for (int i = 0; i < panels.length; i++) {
            panelCombo.add(panels[i].name());
            if (panels[i] == currentDefault) {
                selectedIndex = i;
            }
        }
        panelCombo.select(selectedIndex);
        panelCombo.addListener(SWT.Selection, e -> {
            int idx = panelCombo.getSelectionIndex();
            if (idx >= 0 && idx < panels.length) {
                settings.setDefaultPanel(panels[idx]);
            }
        });

        // Send key mode
        Label sendKeyLabel = new Label(page, SWT.NONE);
        sendKeyLabel.setText("Send message with:");

        Combo sendKeyCombo = new Combo(page, SWT.DROP_DOWN | SWT.READ_ONLY);
        sendKeyCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        String[] sendKeyOptions = {"Ctrl+Enter", "Shift+Enter", "Enter"};
        for (String opt : sendKeyOptions) {
            sendKeyCombo.add(opt);
        }
        int sendKeyIdx = java.util.Arrays.asList(sendKeyOptions).indexOf(settings.getSendKeyMode());
        sendKeyCombo.select(sendKeyIdx >= 0 ? sendKeyIdx : 0);
        sendKeyCombo.addListener(SWT.Selection, e -> {
            int idx = sendKeyCombo.getSelectionIndex();
            if (idx >= 0 && idx < sendKeyOptions.length) {
                settings.setSendKeyMode(sendKeyOptions[idx]);
            }
        });

        return page;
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
    // Settings
    // =========================================================================

    public ClaudeSubappSettings getSubappSettings() {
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
        log.debug("Stopping ClaudeSubapp");

        // Close all open frames
        for (ClaudeFrame frame : new ArrayList<>(openFrames.values())) {
            this.getApp().getFrameManager().removeFrame(frame);
        }
        openFrames.clear();

        // Dispose toolbar button
        if (toolbarButton != null && !toolbarButton.isDisposed()) {
            toolbarButton.dispose();
            toolbarButton = null;
            this.getApp().getToolbar().layout(true);
        }

        // Dispose menu item
        if (menuItem != null && !menuItem.isDisposed()) {
            menuItem.dispose();
            menuItem = null;
        }

        log.info("ClaudeSubapp disposed");
    }
}
