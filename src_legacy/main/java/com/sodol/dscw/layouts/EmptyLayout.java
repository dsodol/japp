package com.sodol.dscw.layouts;

import com.sodol.dscw.App;
import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.DS_SingleRowSettings;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;

/**
 * Empty layout - no panels.
 * All frames go to staging.
 *
 * <p>This class IS the settings - but has no weight fields (no panels to resize).
 */
public class EmptyLayout extends DSLayout implements DS_SingleRowSettings {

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
