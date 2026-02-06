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
 * Seven Panel layout - complex nested splits.
 * Structure:
 * SevenPanelLayout (VERTICAL, single child)
 * └ mainSash (HORIZONTAL)
 * ├ leftSash (VERTICAL)
 * │   ├ LEFT_UPPER
 * │   └ LEFT_LOWER
 * ├ centerSash (VERTICAL)
 * │   ├ centerUpperSash (HORIZONTAL)
 * │   │   ├ CENTER_LEFT
 * │   │   └ CENTER_RIGHT
 * │   └ BOTTOM
 * └ rightSash (VERTICAL)
 * ├ RIGHT_UPPER
 * └ RIGHT_LOWER
 *
 * <p>This class IS the settings - 11 weight fields are persisted directly.
 */
public class SevenPanelLayout extends DSLayout implements DS_SingleRowCfg {

    // Persisted weight fields (11 total)
    // mainSash (3 columns)
    @DS_ORM
    protected int virtualLeftColumn = 15;
    @DS_ORM
    protected int virtualCenterColumn = 70;
    @DS_ORM
    protected int virtualRightColumn = 15;

    // leftSash
    @DS_ORM
    protected int leftUpper = 50;
    @DS_ORM
    protected int leftLower = 50;

    // centerSash
    @DS_ORM
    protected int virtualCenterUpper = 75;
    @DS_ORM
    protected int bottom = 25;

    // rightSash
    @DS_ORM
    protected int rightUpper = 50;
    @DS_ORM
    protected int rightLower = 50;

    // centerUpperSash
    @DS_ORM
    protected int centerLeft = 50;
    @DS_ORM
    protected int centerRight = 50;

    // Transient - not persisted
    private DS_SashForm mainSash;
    private DS_SashForm leftSash;
    private DS_SashForm centerSash;
    private DS_SashForm rightSash;
    private DS_SashForm centerUpperSash;

    public SevenPanelLayout(Composite parent) {
        super(parent, SWT.VERTICAL);
    }

    @Override
    protected void createPanels() {
        // Main horizontal split: left | center | right
        mainSash = new DS_SashForm(this, SWT.HORIZONTAL);
        mainSash.setSashWidth(5);

        // Left column (vertical split)
        leftSash = new DS_SashForm(mainSash, SWT.VERTICAL);
        leftSash.setSashWidth(5);

        DSPanel leftUpperPanel = new DSPanel(this, leftSash, PanelName.LEFT_UPPER);
        panels.put(PanelName.LEFT_UPPER, leftUpperPanel);

        DSPanel leftLowerPanel = new DSPanel(this, leftSash, PanelName.LEFT_LOWER);
        panels.put(PanelName.LEFT_LOWER, leftLowerPanel);

        // Center column (vertical split: upper area | bottom)
        centerSash = new DS_SashForm(mainSash, SWT.VERTICAL);
        centerSash.setSashWidth(5);

        // Center upper (horizontal split: left | right)
        centerUpperSash = new DS_SashForm(centerSash, SWT.HORIZONTAL);
        centerUpperSash.setSashWidth(5);

        DSPanel centerLeftPanel = new DSPanel(this, centerUpperSash, PanelName.CENTER_LEFT);
        panels.put(PanelName.CENTER_LEFT, centerLeftPanel);

        DSPanel centerRightPanel = new DSPanel(this, centerUpperSash, PanelName.CENTER_RIGHT);
        panels.put(PanelName.CENTER_RIGHT, centerRightPanel);

        DSPanel bottomPanel = new DSPanel(this, centerSash, PanelName.BOTTOM);
        panels.put(PanelName.BOTTOM, bottomPanel);

        // Right column (vertical split)
        rightSash = new DS_SashForm(mainSash, SWT.VERTICAL);
        rightSash.setSashWidth(5);

        DSPanel rightUpperPanel = new DSPanel(this, rightSash, PanelName.RIGHT_UPPER);
        panels.put(PanelName.RIGHT_UPPER, rightUpperPanel);

        DSPanel rightLowerPanel = new DSPanel(this, rightSash, PanelName.RIGHT_LOWER);
        panels.put(PanelName.RIGHT_LOWER, rightLowerPanel);

        // Apply weights from fields
        mainSash.setWeights(new int[]{virtualLeftColumn, virtualCenterColumn, virtualRightColumn});
        leftSash.setWeights(new int[]{leftUpper, leftLower});
        centerSash.setWeights(new int[]{virtualCenterUpper, bottom});
        rightSash.setWeights(new int[]{rightUpper, rightLower});
        centerUpperSash.setWeights(new int[]{centerLeft, centerRight});
    }

    @Override
    public void saveWeights() {
        int[] main = mainSash.getWeights();
        if (main != null && main.length == 3) {
            virtualLeftColumn = main[0];
            virtualCenterColumn = main[1];
            virtualRightColumn = main[2];
        }

        int[] left = leftSash.getWeights();
        if (left != null && left.length == 2) {
            leftUpper = left[0];
            leftLower = left[1];
        }

        int[] center = centerSash.getWeights();
        if (center != null && center.length == 2) {
            virtualCenterUpper = center[0];
            bottom = center[1];
        }

        int[] right = rightSash.getWeights();
        if (right != null && right.length == 2) {
            rightUpper = right[0];
            rightLower = right[1];
        }

        int[] centerUp = centerUpperSash.getWeights();
        if (centerUp != null && centerUp.length == 2) {
            centerLeft = centerUp[0];
            centerRight = centerUp[1];
        }
    }

    @Override
    public PanelName[] getAvailablePanels() {
        return new PanelName[]{
                PanelName.LEFT_UPPER,
                PanelName.LEFT_LOWER,
                PanelName.CENTER_LEFT,
                PanelName.CENTER_RIGHT,
                PanelName.RIGHT_UPPER,
                PanelName.RIGHT_LOWER,
                PanelName.BOTTOM
        };
    }

    @Override
    public LayoutName getLayoutName() {
        return LayoutName.SEVEN_PANEL;
    }

    // ORM getters/setters
    public int getVirtualLeftColumn() {
        return virtualLeftColumn;
    }

    public void setVirtualLeftColumn(int w) {
        this.virtualLeftColumn = w;
    }

    public int getVirtualCenterColumn() {
        return virtualCenterColumn;
    }

    public void setVirtualCenterColumn(int w) {
        this.virtualCenterColumn = w;
    }

    public int getVirtualRightColumn() {
        return virtualRightColumn;
    }

    public void setVirtualRightColumn(int w) {
        this.virtualRightColumn = w;
    }

    public int getLeftUpper() {
        return leftUpper;
    }

    public void setLeftUpper(int w) {
        this.leftUpper = w;
    }

    public int getLeftLower() {
        return leftLower;
    }

    public void setLeftLower(int w) {
        this.leftLower = w;
    }

    public int getVirtualCenterUpper() {
        return virtualCenterUpper;
    }

    public void setVirtualCenterUpper(int w) {
        this.virtualCenterUpper = w;
    }

    public int getBottom() {
        return bottom;
    }

    public void setBottom(int w) {
        this.bottom = w;
    }

    public int getRightUpper() {
        return rightUpper;
    }

    public void setRightUpper(int w) {
        this.rightUpper = w;
    }

    public int getRightLower() {
        return rightLower;
    }

    public void setRightLower(int w) {
        this.rightLower = w;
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
