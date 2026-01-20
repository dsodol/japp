package com.sodol.dscw.subapps.far;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for FarFrame (multi-instance).
 *
 * Persists per-instance:
 * - Panel directories (left and right)
 * - Sash weights (horizontal between panels, vertical with terminal)
 * - Panel theme
 * - Panels visibility
 */
public class FarFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;
    @DS_ORM protected String leftPanelDir = "";
    @DS_ORM protected String rightPanelDir = "";
    @DS_ORM protected int horizontalSashWeight = 50;
    @DS_ORM protected int verticalPanelWeight = 70;
    @DS_ORM protected int verticalTerminalWeight = 30;
    @DS_ORM protected String panelTheme = "Blue";
    @DS_ORM protected boolean panelsVisible = true;

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }

    public String getLeftPanelDir() { return leftPanelDir; }
    public void setLeftPanelDir(String d) { this.leftPanelDir = d; }

    public String getRightPanelDir() { return rightPanelDir; }
    public void setRightPanelDir(String d) { this.rightPanelDir = d; }

    public int getHorizontalSashWeight() { return horizontalSashWeight; }
    public void setHorizontalSashWeight(int w) { this.horizontalSashWeight = w; }

    public int getVerticalPanelWeight() { return verticalPanelWeight; }
    public void setVerticalPanelWeight(int w) { this.verticalPanelWeight = w; }

    public int getVerticalTerminalWeight() { return verticalTerminalWeight; }
    public void setVerticalTerminalWeight(int w) { this.verticalTerminalWeight = w; }

    public String getPanelTheme() { return panelTheme; }
    public void setPanelTheme(String t) { this.panelTheme = t; }

    public boolean isPanelsVisible() { return panelsVisible; }
    public void setPanelsVisible(boolean v) { this.panelsVisible = v; }
}
