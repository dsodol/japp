package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SettingsCollectionRow;

/**
 * Row class for selected tab per panel.
 *
 * Table columns:
 * - panelName TEXT (PanelName enum, primary key)
 * - selectedFrameId TEXT (FrameId.toString() of the selected frame)
 *
 * @see SelectedTabsSettings Collection class that holds rows
 */
public class SelectedTabRow implements DS_SettingsCollectionRow {

    @DS_ORM protected PanelName panelName;
    @DS_ORM protected String selectedFrameId;

    // Getters/setters
    public PanelName getPanelName() { return panelName; }
    public void setPanelName(PanelName panelName) { this.panelName = panelName; }

    public String getSelectedFrameId() { return selectedFrameId; }
    public void setSelectedFrameId(String selectedFrameId) { this.selectedFrameId = selectedFrameId; }
}
