package com.sodol.dscw.subapps.kleopatra;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.ui.IconCache;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Subapp for Claude API chat client.
 *
 * Features:
 * - Direct Claude API access (not browser-based)
 * - Multiple chat instances
 * - Split view: chat (left) + logs (right)
 * - Text file attachments
 * - Configurable system prompt
 */
public class KleopatraSubapp implements Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Shared settings ID for subapp-wide configuration. */
    private static final String SHARED_ID = "KleopatraSubapp:shared";

    protected final App app;

    @Override
    public App getApp() {
        return app;
    }

    private final Map<Integer, KleopatraFrame> openFrames = new HashMap<>();
    private int nextInstanceNumber = 1;

    // UI elements for disposal
    private Button toolbarButton;
    private MenuItem menuItem;

    // Settings
    private KleopatraSubappSettings subappSettings;

    public KleopatraSubapp(App app) {
        this.app = app;
    }

    @Override
    public void initSubapp() {
        subappSettings = AppSettings2.load(new KleopatraSubappSettings());

        createToolbarButton();
        createMenuItem();
        log.debug("KleopatraSubapp initialized");
    }

    /**
     * Create the Kleopatra toolbar button.
     */
    private void createToolbarButton() {
        Composite section = this.getApp().getToolbar().getSection(0);
        toolbarButton = new Button(section, SWT.PUSH | SWT.FLAT);

        Image icon = this.getApp().getIconCache().get(IconCache.KLEOPATRA);
        if (icon != null) {
            toolbarButton.setImage(icon);
        } else {
            toolbarButton.setText("K");
        }
        toolbarButton.setToolTipText("New Kleopatra (Ctrl+Shift+K)");
        toolbarButton.addListener(SWT.Selection, e -> createNew());
        this.getApp().getToolbar().layout(true);
        log.debug("Added Kleopatra button to toolbar");
    }

    /**
     * Create the Kleopatra menu item (File → New → Kleopatra).
     */
    private void createMenuItem() {
        Menu newMenu = this.getApp().getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Kleopatra\tCtrl+Shift+K");
        menuItem.setAccelerator(SWT.CTRL | SWT.SHIFT | 'K');
        menuItem.addListener(SWT.Selection, e -> createNew());
        log.debug("Added Kleopatra menu item");
    }

    // =========================================================================
    // Instance Creation
    // =========================================================================

    /**
     * Create a new Kleopatra instance.
     */
    public KleopatraFrame createNew() {
        FrameManager fm = this.getApp().getFrameManager();
        int instanceNum = nextInstanceNumber++;
        PanelName defaultPanel = getDefaultPanel();

        KleopatraFrame frame = new KleopatraFrame(this);
        frame.setInstanceNumber(instanceNum);
        frame.setDefaultPanel(defaultPanel);
        fm.register(frame);

        openFrames.put(instanceNum, frame);
        fm.route(frame.getId(), defaultPanel);

        log.info("Created Kleopatra #{} in panel {}", instanceNum, defaultPanel);
        return frame;
    }

    /**
     * Get the configured default panel for new instances.
     */
    public PanelName getDefaultPanel() {
        // Persistence removed - return default
        return PanelName.CENTER_LEFT;
    }

    // =========================================================================
    // Frame Factory (for Subapp interface)
    // =========================================================================

    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        // No restoration - return null
        return null;
    }

    @Override
    public ContentFrame findExistingFrame(FrameId frameId) {
        return openFrames.values().stream()
                .filter(f -> f.getId().equals(frameId))
                .findFirst()
                .orElse(null);
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    @Override
    public void onFrameClosed(ContentFrame frame) {
        if (frame instanceof KleopatraFrame kf) {
            openFrames.remove(kf.getInstanceNumber());
            log.debug("Closed Kleopatra #{}", kf.getInstanceNumber());
        }
    }

    // =========================================================================
    // Policies
    // =========================================================================

    @Override
    public int getCleanupAgeDays() {
        return 0;  // No persistence
    }

    // =========================================================================
    // Options UI
    // =========================================================================

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        // No options for POC
        return null;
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
        return "Kleopatra";
    }

    // =========================================================================
    // Settings
    // =========================================================================

    public KleopatraSubappSettings getSubappSettings() {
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
        log.debug("Stopping KleopatraSubapp");

        // Close all open frames
        for (KleopatraFrame frame : new ArrayList<>(openFrames.values())) {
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

        log.info("KleopatraSubapp disposed");
    }
}
