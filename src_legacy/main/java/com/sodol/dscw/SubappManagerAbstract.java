package com.sodol.dscw;

import com.sodol.dscw.layouts.DSLayout;
import com.sodol.dscw.layouts.LayoutName;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.subapps.defaultsubapp.EnabledSubappRow;
import com.sodol.dscw.subapps.defaultsubapp.PinnedFramesSettings;
import com.sodol.dscw.subapps.defaultsubapp.DefaultSubapp;
import com.sodol.dscw.subapps.defaultsubapp.DefaultSubappSettings;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Manages subapp registration, initialization, and frame lifecycle.
 *
 * Responsibilities:
 * - Register subapps before initialization
 * - Initialize enabled subapps with context
 * - Restore frames on startup (cleanup old, restore recent)
 * - Save frame states on shutdown
 * - Close frames properly (save state, notify subapp, dispose)
 * - Populate menu with subapp creation items
 */

public abstract class SubappManagerAbstract extends FrameManagerAbstract implements SubappManager {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Map<String, Subapp> subapps = new LinkedHashMap<>();

    //protected static final SubappManager subappManager = new SubappManager();

    /**
     * Initialize all enabled subapps.
     * Call after layout is created.
     *
     * DefaultSubapp is always activated first (it owns the settings that control other subapps).
     * Then other subapps are activated based on settings from DefaultSubapp.
     */

/*
    private SubappManager() {

    }
*/
    @Override
    public void initializeEnabled() {
        // 1. Activate DefaultSubapp first (always enabled, owns settings for other subapps)

        this.initSubapp();
        subapps.put(this.getClass().getName(), this);
        subapps.put(this.getDefaultSubappClasss().getName(), this);

        // 2. Get settings from DefaultSubapp
        DefaultSubappSettings settings = this.getDefaultSubappSettings();

        for (EnabledSubappRow enabledSubappRow: settings.getEnabledSubapps().getRows()) {
            if (!enabledSubappRow.isEnabled()) continue;
            Class<? extends Subapp> subappClass = enabledSubappRow.getSubappClass();
            if (subappClass == this.getClass()) {
                continue;
            }
            if (subappClass == DefaultSubapp.class) {
                continue;
            }
            try {
                Subapp subapp = (Subapp) subappClass.getDeclaredConstructor(new Class<?>[]{App.class}).newInstance(getApp());
                subapps.put(subappClass.getName(), subapp);
                subapp.initSubapp();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    /**
     * Enable a subapp at runtime.
     * Instantiates the subapp and adds it to the registry.
     * Note: No persistence - change is lost on restart.
     *
     * @param subappClass The subapp class to enable
     * @throws RuntimeException if instantiation fails
     */
    @Override
    public void enableSubapp(Class<?> subappClass) {
        String className = subappClass.getName();
        if (subapps.containsKey(className)) {
            log.debug("Subapp already enabled: {}", className);
            return;
        }

        try {
            Subapp subapp = (Subapp) subappClass.getDeclaredConstructor(App.class).newInstance(getApp());
            subapps.put(className, subapp);  // Add to map FIRST
            subapp.initSubapp();                    // THEN initialize

            log.info("Enabled subapp: {}", className);
        } catch (Exception e) {
            log.error("Failed to enable subapp: {}", className, e);
            throw new RuntimeException("Failed to enable subapp: " + className, e);
        }
    }

    /**
     * Disable a subapp at runtime.
     * Disposes the subapp and removes it from the registry.
     * Note: No persistence - change is lost on restart.
     *
     * @param subappClass The subapp class to disable
     */
    @Override
    public void disableSubapp(Class<?> subappClass) {
        // Check if subapp can be disabled
        for (SubappInfo info : KnownSubapps.knownSubApps) {
            if (info.clazz == subappClass && !info.canDisable) {
                log.warn("Cannot disable {}: marked as non-disableable", subappClass.getSimpleName());
                return;
            }
        }

        String className = subappClass.getName();
        Subapp subapp = subapps.get(className);
        if (subapp == null) {
            log.debug("Subapp not enabled: {}", className);
            return;
        }

        // Stop the subapp (closes frames, removes UI elements)
        subapp.stopSubapp();
        subapps.remove(className);

        log.info("Disabled subapp: {}", className);
    }

    /**
     * Get all registered subapps.
     */
    @Override
    public List<Subapp> getAllSubapps() {
        return new ArrayList<>(subapps.values());
    }

    /**
     * Get only enabled subapps.
     */
    @Override
    public List<Subapp> getEnabledSubapps() {
        return subapps.values().stream()
                .collect(Collectors.toList());
    }

    /**
     * Get a specific subapp by ID.
     */
    @Override
    public Subapp getSubapp(String id) {
        return subapps.get(id);
    }

    /**
     * Get a specific subapp by ID with type cast.
     */
    @SuppressWarnings("unchecked")
    @Override
    public <T extends Subapp> T getSubapp(String id, Class<T> type) {
        return type.cast(subapps.get(id));
    }

    /**
     * Get a specific subapp by class.
     * Convenience method for frames to get their owning subapp.
     */
    @Override
    public <T extends Subapp> T getSubapp(Class<T> clazz) {
        return clazz.cast(subapps.get(clazz.getName()));
    }

    /**
     * Find the subapp that owns a frame based on its ID.
     *
     * @param frameId The frame ID
     * @return The owning subapp, or null if not found or subapp is disabled
     */
    @Override
    public Subapp findSubappForFrameId(FrameId frameId) {
        if (frameId == null) return null;
        return getSubapp(frameId.getSubappClass());
    }

    // =========================================================================
    // Restoration and Cleanup
    // =========================================================================

    /**
     * Restore frames on startup.
     * On fresh start: route frames with getDefaultPinned() == true.
     * On normal start: restore pinned frames from SQLite.
     */
    @Override
    public void restoreFrames() {
            PinnedFramesSettings pinnedFrames = getDefaultSubappSettings().getPinnedFrames();
            int count = pinnedFrames.getRows() != null ? pinnedFrames.getRows().size() : 0;
            log.debug("Normal start - restoring {} pinned frames", count);
            restorePinnedFrames(pinnedFrames);
    }

    // =========================================================================
    // Frame Lifecycle
    // =========================================================================

    /**
     * Notify frames of shutdown.
     * Sets all frames to DISPOSED state so they can clean up.
     * Call on shutdown.
     */
    @Override
    public void saveFrameStates() {
        for (ContentFrame frame : getAll()) {
            frame.setFrameState(FrameState.DISPOSED);
        }
        log.debug("Notified frames of shutdown");
    }

    /**
     * Stop all enabled subapps. Call on app shutdown.
     */
    @Override
    public void stopSubapps() {
        for (Subapp subapp : subapps.values()) {
            subapp.stopSubapp();
        }
        subapps.clear();
        log.debug("Stopped all subapps");
    }

    /**
     * Close a frame properly.
     * Deletes persisted state (so frame won't restore), notifies subapp, removes from FrameManager.
     */
    @Override
    public void closeFrame(ContentFrame frame) {
        FrameId frameId = frame.getId();
        Subapp subapp = getSubapp(frameId.getSubappClass());

        // Transition to DISPOSED so frame can clean up
        frame.setFrameState(FrameState.DISPOSED);

        // Notify subapp
        if (subapp != null) {
            subapp.onFrameClosed(frame);
        }

        // Remove and dispose
        removeFrame(frame);
        log.debug("Closed subapp frame: {}", frameId);
    }

    // =========================================================================
    // Menu Integration
    // =========================================================================

    /**
     * Populate a menu with subapp creation items.
     */
    @Override
    public void populateNewMenu(Menu newMenu) {
        var enabledSubapps = getEnabledSubapps();
        log.debug("populateNewMenu: {} enabled subapps", enabledSubapps.size());
        for (Subapp subapp : enabledSubapps) {
            if (subapp.canCreateNew()) {
                MenuItem item = new MenuItem(newMenu, SWT.PUSH);
                item.setText(subapp.getMenuLabel());
                item.addListener(SWT.Selection, e -> createFrameInteractive(subapp));
                log.debug("Added menu item: {}", subapp.getMenuLabel());
            }
        }
    }
    /**
     * Fresh start: route frames with getDefaultPinned() == true to their default panels.
     */
    public void routeDefaultPinnedFrames(LayoutName currentLayout) {
        FrameManagerAbstract fm = this;
        DSLayout layout = fm.getLayout();

        for (ContentFrame frame : fm.getAllFramesInStaging()) {
            if (frame.getDefaultPinned()) {
                PanelName panel = frame.getDefaultPanel();

                // Skip if default panel is STAGING
                if (panel == PanelName.STAGING) {
                    continue;
                }

                // Apply refit if panel doesn't exist in current layout
                panel = refitPanel(panel, layout, currentLayout);
                if (panel == null) {
                    SubappManagerAbstract.log.debug("Panel refits to null, skipping frame {}", frame.getId());
                    continue;
                }

                frame.restorePinnedState(true);
                fm.route(frame.getId(), panel, false);  // Restoration - don't save
                SubappManagerAbstract.log.debug("Routed default-pinned frame: {} to {}", frame.getId(), panel);
            }
        }
    }

    /**
     * Apply panel refit if panel doesn't exist in current layout.
     */
    public PanelName refitPanel(PanelName panel, DSLayout layout, LayoutName currentLayout) {
        if (layout != null && layout.getPanel(panel) == null) {
            PanelName refitted = layout.refit(panel);
            if (refitted == null) {
                return null;
            }
            SubappManagerAbstract.log.debug("Refitting panel {} to {} in layout {}", panel, refitted, currentLayout);
            return refitted;
        }
        return panel;
    }

}
