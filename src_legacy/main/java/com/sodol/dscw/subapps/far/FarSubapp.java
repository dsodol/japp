package com.sodol.dscw.subapps.far;

import com.sodol.dscw.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.settings2.DS_Settings;
import com.sodol.dscw.settings2.SettingsCopier;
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

/**
 * Subapp managing FarFrame instances.
 *
 * Far Manager-style dual-panel file browser with integrated terminal.
 * Panels overlay the terminal; Ctrl+O toggles visibility to reveal terminal.
 */
public class FarSubapp implements Subapp {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    /** Shared settings ID for subapp-wide configuration. */
    private static final String SHARED_ID = "FarSubapp:shared";

    private final Map<Integer, FarFrame> openFrames = new HashMap<>();
    private int nextInstanceNumber = 1;

    // UI elements for disposal
    private Button toolbarButton;
    private MenuItem menuItem;

    // Settings
    private FarSubappSettings subappSettings;

    protected final App app;

    public App getApp() {
        return app;
    }


    public FarSubapp(App app) {
        // Empty - initialization happens in init()
        this.app = app;
    }

    @Override
    public void initSubapp() {
        subappSettings = AppSettings2.load(new FarSubappSettings());

        createToolbarButton();
        createMenuItem();

        if (shouldCreateAtStartup()) {
            createNew();
        }

        log.debug("FarSubapp initialized");
    }

    /**
     * Create the Far toolbar button.
     */
    private void createToolbarButton() {
        Composite section = this.getApp().getToolbar().getSection(0);
        toolbarButton = new Button(section, SWT.PUSH | SWT.FLAT);

        // Load icon - using folder icon for now, could use custom Far-style icon
        Image farIcon = this.getApp().getIconCache().loadScaledIcon(this.getApp().getDisplay(),
            this.getApp().getWorkingDirectory().resolve("data/icons/folder-32.png"), 0.5);
        if (farIcon != null) {
            toolbarButton.setImage(farIcon);
            toolbarButton.addListener(SWT.Dispose, ev -> {
                if (!farIcon.isDisposed()) farIcon.dispose();
            });
        } else {
            toolbarButton.setText("Far");
        }
        toolbarButton.setToolTipText("New Far Panel (Ctrl+Shift+F)");
        toolbarButton.addListener(SWT.Selection, e -> createNew());
        this.getApp().getToolbar().layout(true);
        log.debug("Added Far button to toolbar");
    }

    /**
     * Create the Far menu item (File → New → Far).
     */
    private void createMenuItem() {
        Menu newMenu = this.getApp().getMenu().getNewMenu();
        menuItem = new MenuItem(newMenu, SWT.PUSH);
        menuItem.setText("&Far Panel\tCtrl+Shift+F");
        menuItem.setAccelerator(SWT.CTRL | SWT.SHIFT | 'F');
        menuItem.addListener(SWT.Selection, e -> createNew());
        log.debug("Added Far menu item");
    }

    // =========================================================================
    // Instance Creation
    // =========================================================================

    /**
     * Create a new Far instance.
     */
    public FarFrame createNew() {
        FrameManager fm = this.getApp().getFrameManager();
        int instanceNum = nextInstanceNumber++;
        PanelName defaultPanel = getDefaultPanel();

        FarFrame frame = new FarFrame(this);
        frame.setInstanceNumber(instanceNum);
        fm.register(frame);

        openFrames.put(instanceNum, frame);
        fm.route(frame.getId(), defaultPanel);

        log.info("Created Far #{} in panel {}", instanceNum, defaultPanel);
        return frame;
    }

    /**
     * Get the configured default panel for new instances.
     */
    public PanelName getDefaultPanel() {
        if (subappSettings != null) {
            try {
                return PanelName.valueOf(subappSettings.getDefaultPanel());
            } catch (IllegalArgumentException e) {
                // Invalid panel name in settings
            }
        }
        return PanelName.CENTER_LEFT;
    }

    /**
     * Whether to create a Far instance at startup.
     */
    public boolean shouldCreateAtStartup() {
        return subappSettings != null ? subappSettings.isCreateAtStartup() : false;
    }

    // =========================================================================
    // Frame Factory (for Subapp interface)
    // =========================================================================

    @Override
    public ContentFrame createFrameFromId(FrameId frameId) {
        String suffix = frameId.getSuffix();
        int instanceNum;
        try {
            instanceNum = Integer.parseInt(suffix);
        } catch (NumberFormatException e) {
            log.warn("Invalid frame ID suffix: {}", suffix);
            return null;
        }

        // Update nextInstanceNumber if needed
        if (instanceNum >= nextInstanceNumber) {
            nextInstanceNumber = instanceNum + 1;
        }

        FarFrame frame = new FarFrame(this);
        frame.setInstanceNumber(instanceNum);

        this.getApp().getFrameManager().register(frame);
        openFrames.put(instanceNum, frame);
        log.info("Restored Far #{}", instanceNum);
        return frame;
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
        if (frame instanceof FarFrame ff) {
            openFrames.remove(ff.getInstanceNumber());
            log.debug("Closed Far #{}", ff.getInstanceNumber());
        }
    }

    // =========================================================================
    // Policies
    // =========================================================================

    @Override
    public int getCleanupAgeDays() {
        return 30;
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
        if (workCopy instanceof FarSubappSettings incoming) {
            SettingsCopier.copy(subappSettings, incoming);
            AppSettings2.save(subappSettings);
            log.debug("FarSubapp settings updated from dialog");
        }
    }

    @Override
    public Control createOptionsPage(Composite parent, DS_Settings workCopy) {
        FarSubappSettings settings = (FarSubappSettings) workCopy;
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(2, false));

        // Create at startup checkbox
        Button startupCheckbox = new Button(page, SWT.CHECK);
        startupCheckbox.setText("Create Far instance at startup");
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

        String currentDefault = settings.getDefaultPanel();
        int selectedIndex = 0;

        for (int i = 0; i < panels.length; i++) {
            panelCombo.add(panels[i].name());
            if (panels[i].name().equals(currentDefault)) {
                selectedIndex = i;
            }
        }
        panelCombo.select(selectedIndex);
        panelCombo.addListener(SWT.Selection, e -> {
            int idx = panelCombo.getSelectionIndex();
            if (idx >= 0 && idx < panels.length) {
                settings.setDefaultPanel(panels[idx].name());
            }
        });

        return page;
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
        return "Far Panel";
    }

    // =========================================================================
    // Settings
    // =========================================================================

    public FarSubappSettings getSubappSettings() {
        return subappSettings;
    }

    @Override
    public void saveSubapp() {
        if (subappSettings != null) {
            AppSettings2.save(subappSettings);
        }
    }

    // =========================================================================
    // Shutdown
    // =========================================================================

    @Override
    public void stopSubapp() {
        log.debug("Stopping FarSubapp");

        // Close all open frames
        for (FarFrame frame : new ArrayList<>(openFrames.values())) {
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

        log.info("FarSubapp disposed");
    }
}
