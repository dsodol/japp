package com.sodol.japp.ui.options;

import com.sodol.japp.core.cfg.DS_Cfg;
import org.eclipse.swt.widgets.Composite;

/**
 * Interface for providing tabs to the OptionsDialog.
 *
 * Implementers can either:
 * - Return a DS_Cfg from getCfg() for auto-generated UI
 * - Override createContent() for custom UI (takes precedence)
 */
public interface OptionsDlgTabProducer {

    /**
     * Create a simple tab producer for auto-generated UI from a DS_Cfg.
     */
    static OptionsDlgTabProducer of(String tabName, DS_Cfg cfg) {
        return new OptionsDlgTabProducer() {
            @Override public String getTabName() { return tabName; }
            @Override public DS_Cfg getCfg() { return cfg; }
        };
    }
    
    /**
     * The name displayed on the tab.
     */
    String getTabName();
    
    /**
     * Return a DS_Cfg object for auto-generated UI.
     * If createContent() is overridden to do something, this is ignored.
     * 
     * @return The configuration object, or null if using custom UI
     */
    default DS_Cfg getCfg() {
        return null;
    }
    
    /**
     * Create custom content for this tab.
     * Default implementation auto-generates UI from getCfg().
     * Override for fully custom UI.
     * 
     * @param parent The parent composite for the tab content
     * @param editInfo The edit info tree (for auto-generated UI, can be ignored for custom)
     */
    default void createContent(Composite parent, CfgEditInfo editInfo) {
        // Default: auto-generate from getCfg() - handled by OptionsDialog
    }
    
    /**
     * Returns true if this producer uses custom UI (overrides createContent).
     * Default is false (auto-generate from getCfg).
     */
    default boolean hasCustomUI() {
        return false;
    }

    /**
     * Called after edits are applied to the config.
     * Implementers should update their UI to reflect new config values.
     */
    default void onConfigUpdated() {
        // Default: no action
    }
}
