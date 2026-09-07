package com.sodol.japp.core;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.ui.options.CfgEditUtils;
import com.sodol.japp.ui.options.CfgUI;
import com.sodol.japp.ui.options.OptionsDlgTabProducer;
import org.eclipse.swt.widgets.Composite;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Base class for subapps. Subapps are optional modules that can be enabled/disabled.
 * Implements OptionsDlgTabProducer — subapp IS its own options producer.
 */
public abstract class Subapp implements OptionsDlgTabProducer {

    protected final App app;

    // All frames owned by this subapp
    protected final Set<ContentFrame> frames = new HashSet<>();

    // Singleton frames indexed by class name (for restoration)
    protected final Map<String, ContentFrame> singletonFrames = new HashMap<>();

    protected Subapp(App app) {
        this.app = app;
    }

    public App getApp() {
        return app;
    }

    // =========================================================================
    // Frame Tracking
    // =========================================================================

    /**
     * Register a frame with this subapp.
     * Called automatically from ContentFrame constructor.
     * Singleton frames are also indexed by class name for restoration.
     */
    protected void addFrame(ContentFrame frame) {
        frames.add(frame);
        if (frame instanceof SingletonFrame) {
            singletonFrames.put(frame.getClass().getName(), frame);
        }
    }

    // =========================================================================
    // Frame Factory
    // =========================================================================

    /**
     * Recreate a frame from persisted identity.
     * Called during startup restoration.
     * Default: looks up singleton frames by class name.
     * Multi-instance subapps should override for custom restoration.
     *
     * @param frameClassName The frame class name (e.g., "TextEditorFrame")
     * @param suffix JSON object containing frame identity/configuration
     * @return The created frame, or null if invalid (e.g., file deleted)
     */
    public ContentFrame getOrCreateFrame(String frameClassName, ObjectNode suffix) {
        ContentFrame frame = singletonFrames.get(frameClassName);
        if (frame != null && suffix != null) {
            frame.loadPersistenceSuffix(suffix);
        }
        return frame;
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

    /**
     * Called when app configuration changes (fonts, etc.).
     * Propagates to all frames owned by this subapp.
     */
    public void onAppConfigChanged() {
        for (ContentFrame frame : frames) {
            frame.onAppConfigChanged();
        }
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

    /** Ask before disabling a subapp whose frames still contain unsaved changes. */
    public boolean canStopSubapp() {
        for (ContentFrame frame : new java.util.ArrayList<>(frames)) {
            if (!frame.isDisposed() && !frame.canClose()) return false;
        }
        return true;
    }

    /**
     * Stop this subapp. Called on app shutdown or when disabled at runtime.
     * Must stop background tasks (servers, threads), remove UI elements, and close frames.
     */
    public abstract void stopSubapp();
}
