package com.sodol.dscw.subapps.gitgui;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for GitGuiFrame (multi-instance).
 *
 * Persists per-instance:
 * - Selected project index
 * - View mode (flat or tree)
 */
public class GitGuiFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;
    @DS_ORM protected int selectedProjectIndex = 0;
    @DS_ORM protected boolean flatView = false;

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }

    public int getSelectedProjectIndex() { return selectedProjectIndex; }
    public void setSelectedProjectIndex(int i) { this.selectedProjectIndex = i; }

    public boolean isFlatView() { return flatView; }
    public void setFlatView(boolean f) { this.flatView = f; }
}
