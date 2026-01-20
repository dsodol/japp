package com.sodol.dscw;

import com.sodol.dscw.settings2.DS_Settings;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;

public interface Subapp {

    // =========================================================================
    // Frame Factory
    // =========================================================================

    /**
     * Recreate a frame from a persisted frame ID.
     * Called during startup restoration.
     *
     * @param frameId The frame identifier (subappClass, frameClass, suffix)
     * @return The created frame, or null if invalid (e.g., file deleted)
     */
    ContentFrame createFrameFromId(FrameId frameId);

    /**
     * Check if a frame with this ID is already open.
     * Used for deduplication.
     *
     * @param frameId The frame identifier to check
     * @return Existing frame, or null if not open
     */
    ContentFrame findExistingFrame(FrameId frameId);

    // =========================================================================
    // Lifecycle
    // =========================================================================

    /**
     * Initialize the subapp after registration.
     * Called after subapp is added to SubappManager's map.
     * Create frames, toolbar buttons, menu items here — NOT in constructor.
     */
     void initSubapp();

    /**
     * Called when a frame managed by this subapp is closed.
     * Remove from internal tracking.
     */
    void onFrameClosed(ContentFrame frame);

    // =========================================================================
    // Policies
    // =========================================================================

    /**
     * Days after which persisted frames are cleaned up.
     * Default: 30. Override to change.
     */
    default int getCleanupAgeDays() {
        return 30;
    }

    // =========================================================================
    // Options UI
    // =========================================================================

    /**
     * Get subapp settings for options dialog.
     * Dialog creates a work copy from this, passes it to createOptionsPage(),
     * and calls updateSettings() with the work copy on OK.
     *
     * @return The subapp's settings, or null if no configurable settings
     */
    default DS_Settings getOptionsSettings() { return null; }

    /**
     * Create the options page for this subapp.
     * Called by OptionsDialog to build per-subapp settings.
     * Bind controls to the work copy — changes will be applied via updateSettings() on OK.
     *
     * @param parent Parent composite
     * @param workCopy Work copy of settings to bind controls to (null if getSettings() returned null)
     * @return The created control, or null if no options
     */
    Control createOptionsPage(Composite parent, DS_Settings workCopy);

    /**
     * Update settings from options dialog.
     * Called when user clicks OK with the work copy.
     * Subapp should: copy into own settings, apply runtime changes, save.
     *
     * @param workCopy The updated settings (work copy from dialog)
     */
    default void updateSettings(DS_Settings workCopy) {}

    // =========================================================================
    // Menu Integration
    // =========================================================================

    /**
     * Whether this subapp supports creating new instances via menu.
     * If true, getMenuLabel() is used for the menu item.
     */
    boolean canCreateNew();

    /**
     * Menu label for creating a new instance.
     * Only called if canCreateNew() returns true.
     */
    String getMenuLabel();

    // =========================================================================
    // Lifecycle
    // =========================================================================

    /**
     * Save subapp settings.
     * Called during app shutdown before stop().
     * Subapps with persistent state should override.
     */
    default void saveSubapp() {}

    /**
     * Stop this subapp. Called on app shutdown or when disabled at runtime.
     * Must stop background tasks (servers, threads), remove UI elements, and close frames.
     */
    void stopSubapp();

    App getApp();
}
