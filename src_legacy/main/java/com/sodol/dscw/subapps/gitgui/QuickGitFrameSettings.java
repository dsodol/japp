package com.sodol.dscw.subapps.gitgui;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for QuickGitFrame (multi-instance).
 *
 * Persists per-instance:
 * - Sash weights (commit list vs diff view)
 */
public class QuickGitFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;
    @DS_ORM protected int commitListWeight = 30;
    @DS_ORM protected int diffViewWeight = 70;

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }

    public int getCommitListWeight() { return commitListWeight; }
    public void setCommitListWeight(int w) { this.commitListWeight = w; }

    public int getDiffViewWeight() { return diffViewWeight; }
    public void setDiffViewWeight(int w) { this.diffViewWeight = w; }
}
