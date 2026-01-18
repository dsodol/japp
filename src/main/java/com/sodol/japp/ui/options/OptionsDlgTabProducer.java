package com.sodol.japp.ui.options;

import org.eclipse.swt.widgets.Composite;

/**
 * Interface for providing tabs to the OptionsDialog.
 *
 * Implementers return CfgUI from createCfgUI(). On OK, onApply() is called.
 */
public interface OptionsDlgTabProducer {

    /**
     * The name displayed on the tab.
     */
    String getOptionsDlgTabName();

    /**
     * Create content using the CfgUI approach.
     * Returns CfgUI for dialog to manage. Dialog passes it back via onApply().
     *
     * @param parent The parent composite to create content in
     * @return CfgUI wrapping the panel, or null if no configuration available
     */
    CfgUI createOptionsDlgCfgUI(Composite parent);

    /**
     * Called on OK with the CfgUI to apply changes.
     * Producer controls when/how to apply (can access old config values first).
     * Default implementation just calls cfgUI.apply().
     *
     * @param cfgUI The CfgUI returned from createCfgUI()
     */
    default void onOptionsDlgApply(CfgUI cfgUI) {
        if (cfgUI != null) {
            cfgUI.apply();
        }
    }
}
