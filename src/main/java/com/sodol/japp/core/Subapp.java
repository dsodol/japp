package com.sodol.japp.core;

// Commented out - no japp analog yet:
// import com.sodol.dscw.settings2.DS_Settings;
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

    // Commented out - DS_Settings has no japp analog yet:
    // default DS_Settings getOptionsSettings() { return null; }
    // Control createOptionsPage(Composite parent, DS_Settings workCopy);
    // default void updateSettings(DS_Settings workCopy) {}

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
