package com.sodol.japp.ui.options;

import com.sodol.japp.core.cfg.DS_Cfg;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;

import java.util.List;

/**
 * Wrapper for config UI panels.
 * Can wrap a single generated config panel, or compose multiple CfgUI children.
 */
public class CfgUI {
    private final Composite panel;
    private final CfgEditInfo editInfo;  // nullable
    private final List<CfgUI> children;  // for composition

    // Existing constructor (for generated config UI)
    CfgUI(Group panel, CfgEditInfo editInfo) {
        this.panel = panel;
        this.editInfo = editInfo;
        this.children = List.of();
    }

    // For subclasses like StartableStoppableServiceCfgUI
    protected CfgUI(Composite panel) {
        this.panel = panel;
        this.editInfo = null;
        this.children = List.of();
    }

    // For composition
    public CfgUI(CfgUI... children) {
        this.panel = null;
        this.editInfo = null;
        this.children = List.of(children);
    }

    public Composite getPanel() {
        return panel;
    }

    /**
     * Apply edited values back to the config object.
     */
    public void apply() {
        if (editInfo != null) {
            CfgEditUtils.applyEdits((DS_Cfg) editInfo.getSourceObject(), editInfo);
        }
        for (CfgUI child : children) {
            child.apply();
        }
    }

    /**
     * Enable or disable all fields in the panel.
     */
    public void setEnabled(boolean enabled) {
        if (panel != null) {
            setEnabledRecursive(panel, enabled);
        }
        for (CfgUI child : children) {
            child.setEnabled(enabled);
        }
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
