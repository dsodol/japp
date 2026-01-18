package com.sodol.japp.ui.options;

import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;

/**
 * Wrapper for auto-generated config UI.
 * Contains the beveled panel and working copy (editInfo).
 * Producer creates via CfgEditUtils.generateUIFromCfg(), returns to dialog.
 * Dialog passes back on OK, producer calls apply().
 */
public class CfgUI {
    private final Group panel;
    private final CfgEditInfo editInfo;

    CfgUI(Group panel, CfgEditInfo editInfo) {
        this.panel = panel;
        this.editInfo = editInfo;
    }

    public Composite getPanel() {
        return panel;
    }

    /**
     * Apply edited values back to the config object.
     */
    public void apply() {
        CfgEditUtils.applyEdits((com.sodol.japp.core.cfg.DS_Cfg) editInfo.getSourceObject(), editInfo);
    }

    /**
     * Enable or disable all fields in the panel.
     */
    public void setEnabled(boolean enabled) {
        setEnabledRecursive(panel, enabled);
    }

    private void setEnabledRecursive(Control control, boolean enabled) {
        control.setEnabled(enabled);
        if (control instanceof Composite comp) {
            for (Control child : comp.getChildren()) {
                setEnabledRecursive(child, enabled);
            }
        }
    }
}
