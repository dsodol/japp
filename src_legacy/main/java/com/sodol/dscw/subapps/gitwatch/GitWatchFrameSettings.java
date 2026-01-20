package com.sodol.dscw.subapps.gitwatch;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for GitWatchFrame (multi-instance).
 *
 * Note: Global pause state is managed by GitWatchSubappSettings, not here.
 * This settings class is minimal - just supports the instance_id pattern.
 */
public class GitWatchFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }
}
