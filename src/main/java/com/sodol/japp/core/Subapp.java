package com.sodol.japp.core;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.OptionsDlgTabProducer;
import org.eclipse.swt.widgets.Composite;

/**
 * Subapp interface. Subapps are optional modules that can be enabled/disabled.
 * Extends OptionsDlgTabProducer — subapp IS its own options producer.
 */
public interface Subapp extends OptionsDlgTabProducer {

    // =========================================================================
    // Frame Factory
    // =========================================================================

    /**
     * Recreate a frame from persisted identity.
     * Called during startup restoration.
     *
     * @param frameClassName The frame class name (e.g., "TextEditorFrame")
     * @param suffix JSON object containing frame identity/configuration
     * @return The created frame, or null if invalid (e.g., file deleted)
     */
    ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix);

    /**
     * Check if a frame with this identity is already open.
     * Used for deduplication.
     *
     * @param frameClass The frame class
     * @param id The distinguishing id (null for singletons)
     * @return Existing frame, or null if not open
     */
    //ContentFrame findExistingFrame(Class<? extends ContentFrame> frameClass, String id);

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
    // OptionsDlgTabProducer default implementations
    // Subapp IS its own options producer
    // =========================================================================

    /**
     * Tab name derived from class name: "DemoMcpSubapp" → "Demo Mcp"
     */
    @Override
    default String getOptionsDlgTabName() {
        String name = getClass().getSimpleName();
/*
        if (name.endsWith("Subapp")) {
            name = name.substring(0, name.length() - 6);
        }
        return name.replaceAll("([a-z])([A-Z])", "$1 $2");
*/
        return name;
    }

    /**
     * Default: auto-generates UI if subapp implements DS_SingleRowCfg.
     * Override for custom UI with buttons, etc.
     */
    @Override
    default CfgUI createOptionsDlgCfgUI(Composite parent) {
        if (this instanceof DS_SingleRowCfg cfg) {
            return CfgEditUtils.generateUIFromCfg(parent, getOptionsDlgTabName(), cfg);
        }
        return null;
    }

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
