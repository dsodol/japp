package com.sodol.japp.core.layouts;

import com.sodol.japp.core.App;
import com.sodol.japp.core.DSPanel;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;

/**
 * Center + Log layout - vertical split.
 * Two panels: CENTER_LEFT (top, 75%) + BOTTOM (log, 25%).
 *
 * <p>This class IS the settings - weight fields are persisted directly.
 */
public class CenterLogLayout extends DSLayout implements DS_SingleRowCfg {

    // Persisted weight fields
    @DS_ORM
    protected int centerWeight = 75;
    @DS_ORM
    protected int bottomWeight = 25;

    public CenterLogLayout(Composite parent) {
        super(parent, SWT.VERTICAL);
    }

    @Override
    protected void createPanels() {
        DSPanel center = new DSPanel(this, this, PanelName.CENTER_LEFT);
        panels.put(PanelName.CENTER_LEFT, center);

        DSPanel bottom = new DSPanel(this, this, PanelName.BOTTOM);
        panels.put(PanelName.BOTTOM, bottom);

        // Apply weights from fields
        setWeights(new int[]{centerWeight, bottomWeight});
    }

    @Override
    public void saveWeights() {
        int[] w = getWeights();
        if (w != null && w.length == 2) {
            centerWeight = w[0];
            bottomWeight = w[1];
        }
    }

    @Override
    public PanelName[] getAvailablePanels() {
        return new PanelName[]{PanelName.CENTER_LEFT, PanelName.BOTTOM};
    }

    @Override
    public LayoutName getLayoutName() {
        return LayoutName.CENTER_LOG;
    }

    // ORM getters/setters
    public int getCenterWeight() {
        return centerWeight;
    }

    public void setCenterWeight(int w) {
        this.centerWeight = w;
    }

    public int getBottomWeight() {
        return bottomWeight;
    }

    public void setBottomWeight(int w) {
        this.bottomWeight = w;
    }
}
