package com.sodol.japp.core.layouts;

import com.sodol.japp.core.App;
import com.sodol.japp.core.DSPanel;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.core.swt.DS_SashForm;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;

/**
 * Five Panel layout - nested splits.
 * Structure:
 * FivePanelLayout (VERTICAL)
 * ├ topSash (HORIZONTAL)
 * │   ├ left (DSPanel)
 * │   ├ centerSash (HORIZONTAL)
 * │   │   ├ centerLeft (DSPanel)
 * │   │   └ centerRight (DSPanel)
 * │   └ right (DSPanel)
 * └ bottom (DSPanel)
 * <p>
 * Panels: LEFT, CENTER_LEFT, CENTER_RIGHT, RIGHT, BOTTOM
 * Default proportions: vertical 75/25, top 15/70/15, center 50/50.
 *
 * <p>This class IS the settings - weight fields are persisted directly.
 */
public class FivePanelLayout extends DSLayout implements DS_SingleRowCfg {

    // Persisted weight fields
    // Main vertical split (this)
    @DS_ORM
    protected int virtualTopArea = 75;
    @DS_ORM
    protected int bottom = 25;

    // Top horizontal split (topSash)
    @DS_ORM
    protected int leftUpper = 15;
    @DS_ORM
    protected int virtualCenterArea = 70;
    @DS_ORM
    protected int rightUpper = 15;

    // Center horizontal split (centerSash)
    @DS_ORM
    protected int centerLeft = 50;
    @DS_ORM
    protected int centerRight = 50;

    // Transient - not persisted
    private DS_SashForm topSash;
    private DS_SashForm centerSash;

    public FivePanelLayout(Composite parent) {
        super(parent, SWT.VERTICAL);
    }

    @Override
    protected void createPanels() {
        // Top section (horizontal split: left | center area | right)
        topSash = new DS_SashForm(this, SWT.HORIZONTAL);
        topSash.setSashWidth(5);

        DSPanel left = new DSPanel(this, topSash, PanelName.LEFT_UPPER);
        panels.put(PanelName.LEFT_UPPER, left);

        // Center area (horizontal split: centerLeft | centerRight)
        centerSash = new DS_SashForm(topSash, SWT.HORIZONTAL);
        centerSash.setSashWidth(5);

        DSPanel centerLeftPanel = new DSPanel(this, centerSash, PanelName.CENTER_LEFT);
        panels.put(PanelName.CENTER_LEFT, centerLeftPanel);

        DSPanel centerRightPanel = new DSPanel(this, centerSash, PanelName.CENTER_RIGHT);
        panels.put(PanelName.CENTER_RIGHT, centerRightPanel);

        DSPanel right = new DSPanel(this, topSash, PanelName.RIGHT_UPPER);
        panels.put(PanelName.RIGHT_UPPER, right);

        // Bottom section
        DSPanel bottomPanel = new DSPanel(this, this, PanelName.BOTTOM);
        panels.put(PanelName.BOTTOM, bottomPanel);

        // Apply weights from fields
        setWeights(new int[]{virtualTopArea, bottom});
        topSash.setWeights(new int[]{leftUpper, virtualCenterArea, rightUpper});
        centerSash.setWeights(new int[]{centerLeft, centerRight});
    }

    @Override
    public void saveWeights() {
        // Main vertical split
        int[] mainW = getWeights();
        if (mainW != null && mainW.length == 2) {
            virtualTopArea = mainW[0];
            bottom = mainW[1];
        }

        // Top horizontal split
        int[] topW = topSash.getWeights();
        if (topW != null && topW.length == 3) {
            leftUpper = topW[0];
            virtualCenterArea = topW[1];
            rightUpper = topW[2];
        }

        // Center split
        int[] centerW = centerSash.getWeights();
        if (centerW != null && centerW.length == 2) {
            centerLeft = centerW[0];
            centerRight = centerW[1];
        }
    }

    @Override
    public PanelName[] getAvailablePanels() {
        return new PanelName[]{
                PanelName.LEFT_UPPER,
                PanelName.CENTER_LEFT,
                PanelName.CENTER_RIGHT,
                PanelName.RIGHT_UPPER,
                PanelName.BOTTOM
        };
    }

    @Override
    public LayoutName getLayoutName() {
        return LayoutName.FIVE_PANEL;
    }

    // ORM getters/setters
    public int getVirtualTopArea() {
        return virtualTopArea;
    }

    public void setVirtualTopArea(int w) {
        this.virtualTopArea = w;
    }

    public int getBottom() {
        return bottom;
    }

    public void setBottom(int w) {
        this.bottom = w;
    }

    public int getLeftUpper() {
        return leftUpper;
    }

    public void setLeftUpper(int w) {
        this.leftUpper = w;
    }

    public int getVirtualCenterArea() {
        return virtualCenterArea;
    }

    public void setVirtualCenterArea(int w) {
        this.virtualCenterArea = w;
    }

    public int getRightUpper() {
        return rightUpper;
    }

    public void setRightUpper(int w) {
        this.rightUpper = w;
    }

    public int getCenterLeft() {
        return centerLeft;
    }

    public void setCenterLeft(int w) {
        this.centerLeft = w;
    }

    public int getCenterRight() {
        return centerRight;
    }

    public void setCenterRight(int w) {
        this.centerRight = w;
    }
}
