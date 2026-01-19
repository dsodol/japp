package com.sodol.japp.core;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.OptionsDlgTabProducer;
import org.eclipse.swt.widgets.Composite;

/**
 * Base class for subapps. Subapps are optional modules that can be enabled/disabled.
 * Implements OptionsDlgTabProducer — subapp IS its own options producer.
 */
public abstract class Subapp implements OptionsDlgTabProducer {

    protected final App app;

    protected Subapp(App app) {
        this.app = app;
    }

    public App getApp() {
        return app;
    }

    // =========================================================================
    // Frame Factory
    // =========================================================================

    /**
     * Recreate a frame from persisted identity.
     * Called during startup restoration.
     * Default returns null (service subapps don't restore frames).
     *
     * @param frameClassName The frame class name (e.g., "TextEditorFrame")
     * @param suffix JSON object containing frame identity/configuration
     * @return The created frame, or null if invalid (e.g., file deleted)
     */
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        return null;
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    /**
     * Initialize the subapp after registration.
     * Called after subapp is added to SubappManager's map.
     * Create frames, toolbar buttons, menu items here — NOT in constructor.
     */
    public abstract void initSubapp();

    /**
     * Called when a frame managed by this subapp is closed.
     * Remove from internal tracking.
     * Default does nothing.
     */
    public void onFrameClosed(ContentFrame frame) {
    }

    // =========================================================================
    // Policies
    // =========================================================================

    /**
     * Days after which persisted frames are cleaned up.
     * Default: 30. Override to change.
     */
    public int getCleanupAgeDays() {
        return 30;
    }

    // =========================================================================
    // OptionsDlgTabProducer implementations
    // Subapp IS its own options producer
    // =========================================================================

    /**
     * Tab name derived from class name: "DemoMcpSubapp"
     */
    @Override
    public String getOptionsDlgTabName() {
        return getClass().getSimpleName();
    }

    /**
     * Default: auto-generates UI if subapp implements DS_SingleRowCfg.
     * Override for custom UI with buttons, etc.
     */
    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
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
     * Default: false.
     */
    public boolean canCreateNew() {
        return false;
    }

    /**
     * Menu label for creating a new instance.
     * Only called if canCreateNew() returns true.
     * Default: class simple name.
     */
    public String getMenuLabel() {
        return getClass().getSimpleName();
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    /**
     * Save subapp settings.
     * Called during app shutdown before stop().
     * Subapps with persistent state should override.
     */
    public void saveSubapp() {
    }

    /**
     * Stop this subapp. Called on app shutdown or when disabled at runtime.
     * Must stop background tasks (servers, threads), remove UI elements, and close frames.
     */
    public abstract void stopSubapp();
}
