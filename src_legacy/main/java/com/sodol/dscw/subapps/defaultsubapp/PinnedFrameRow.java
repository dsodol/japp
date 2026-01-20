package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.FrameId;
import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SettingsCollectionRow;

/**
 * Row class for pinned frames — defines the table structure.
 *
 * This is the row class for {@link PinnedFramesSettings} (the collection class).
 * Protected fields become table columns; FrameId is flattened to three columns.
 *
 * Table: com_sodol_dscw_subapps_defaultsubapp_PinnedFrameRow
 * Columns:
 * - frameId_subappClass TEXT (composite key part 1)
 * - frameId_frameClass TEXT (composite key part 2)
 * - frameId_suffix TEXT (composite key part 3)
 * - panel TEXT (PanelName enum)
 * - tabIndex INTEGER
 *
 * @see PinnedFramesSettings Collection class that holds rows
 */
public class PinnedFrameRow implements DS_SettingsCollectionRow {

    // Composite key — flattened to frameId_subappClass, frameId_frameClass, frameId_suffix
    @DS_ORM protected FrameId frameId;

    // Data fields
    @DS_ORM protected PanelName panel;
    @DS_ORM protected int tabIndex = 0;

    public PinnedFrameRow() {
    }

    public PinnedFrameRow(FrameId frameId, PanelName panel, int tabIndex) {
        this.frameId = frameId;
        this.panel = panel;
        this.tabIndex = tabIndex;
    }

    @Override
    public boolean shouldFlatten(String fieldName) {
        return "frameId".equals(fieldName);
    }

    // Accessors
    public FrameId getFrameId() { return frameId; }
    public void setFrameId(FrameId frameId) { this.frameId = frameId; }

    public PanelName getPanel() { return panel; }
    public void setPanel(PanelName panel) { this.panel = panel; }

    public int getTabIndex() { return tabIndex; }
    public void setTabIndex(int tabIndex) { this.tabIndex = tabIndex; }
}
