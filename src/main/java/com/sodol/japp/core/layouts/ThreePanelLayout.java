package com.sodol.japp.core.layouts;

import com.sodol.japp.core.App;
import com.sodol.japp.core.DSPanel;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;

/**
 * Three Panel layout - horizontal split.
 * Three panels: LEFT, CENTER, RIGHT.
 * Default proportions: 20% / 60% / 20%.
 *
 * <p>This class IS the settings - weight fields are persisted directly.
 */
public class ThreePanelLayout extends DSLayout implements DS_SingleRowCfg {

    // Persisted weight fields
    @DS_ORM
    protected int leftWeight = 20;
    @DS_ORM
    protected int centerWeight = 60;
    @DS_ORM
    protected int rightWeight = 20;

    public ThreePanelLayout(Composite parent) {
        super(parent, SWT.HORIZONTAL);
    }

    @Override
    protected void createPanels() {
        DSPanel left = new DSPanel(this, this, PanelName.LEFT_UPPER);
        panels.put(PanelName.LEFT_UPPER, left);

        DSPanel center = new DSPanel(this, this, PanelName.CENTER_LEFT);
        panels.put(PanelName.CENTER_LEFT, center);

        DSPanel right = new DSPanel(this, this, PanelName.RIGHT_UPPER);
        panels.put(PanelName.RIGHT_UPPER, right);

        // Apply weights from fields (loaded or defaults)
        setWeights(new int[]{leftWeight, centerWeight, rightWeight});
    }

    @Override
    public void saveWeights() {
        int[] w = getWeights();
        if (w != null && w.length == 3) {
            leftWeight = w[0];
            centerWeight = w[1];
            rightWeight = w[2];
        }
    }

    @Override
    public PanelName[] getAvailablePanels() {
        return new PanelName[]{PanelName.LEFT_UPPER, PanelName.CENTER_LEFT, PanelName.RIGHT_UPPER};
    }

    @Override
    public LayoutName getLayoutName() {
        return LayoutName.THREE_PANEL;
    }

    // ORM getters/setters
    public int getLeftWeight() {
        return leftWeight;
    }

    public void setLeftWeight(int w) {
        this.leftWeight = w;
    }

    public int getCenterWeight() {
        return centerWeight;
    }

    public void setCenterWeight(int w) {
        this.centerWeight = w;
    }

    public int getRightWeight() {
        return rightWeight;
    }

    public void setRightWeight(int w) {
        this.rightWeight = w;
    }
}
