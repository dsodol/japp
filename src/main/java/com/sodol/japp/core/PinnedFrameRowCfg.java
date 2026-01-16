package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_CfgCollectionRow;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;

/**
 * Row representing a pinned frame's saved state.
 *
 * <p>Stores which panel the frame is in and its tab order within that panel.
 */
public class PinnedFrameRowCfg implements DS_CfgCollectionRow, Comparable {

    @DS_ORM @DS_Key
    protected FrameIdCfg frameId = new FrameIdCfg();

    @DS_ORM protected PanelName panel;

    @DS_ORM protected int tabIndex = 0;

    public PinnedFrameRowCfg() {
    }

    public FrameIdCfg getFrameId() {
        return frameId;
    }

    public PanelName getPanel() {
        return panel;
    }

    public void setPanel(PanelName panel) {
        this.panel = panel;
    }

    public int getTabIndex() {
        return tabIndex;
    }

    public void setTabIndex(int tabIndex) {
        this.tabIndex = tabIndex;
    }

    @Override
    public int compareTo(Object o) {
        return Integer.compare(tabIndex, ((PinnedFrameRowCfg)o).tabIndex);
    }
}
