package com.sodol.japp.core.layouts;

import com.sodol.japp.core.App;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;

/**
 * Empty layout - no panels.
 * All frames go to staging.
 *
 * <p>This class IS the settings - but has no weight fields (no panels to resize).
 */
public class EmptyLayout extends DSLayout implements DS_SingleRowCfg {

    public EmptyLayout(Composite parent, App app) {
        super(parent, SWT.HORIZONTAL, app);
    }

    @Override
    protected void createPanels() {
        // No panels
    }

    @Override
    public void saveWeights() {
        // No weights to save - empty layout
    }

    @Override
    public PanelName[] getAvailablePanels() {
        return new PanelName[0];
    }

    @Override
    public LayoutName getLayoutName() {
        return LayoutName.EMPTY;
    }
}
