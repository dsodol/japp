package com.sodol.dscw.subapps.claude;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for ClaudeFrame (multi-instance).
 *
 * Persists per-instance:
 * - Sash weights (browser vs input area)
 * - Web input visibility state
 */
public class ClaudeFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;
    @DS_ORM protected int browserWeight = 80;
    @DS_ORM protected int inputWeight = 20;
    @DS_ORM protected boolean webInputHidden = false;

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }

    public int getBrowserWeight() { return browserWeight; }
    public void setBrowserWeight(int browserWeight) { this.browserWeight = browserWeight; }

    public int getInputWeight() { return inputWeight; }
    public void setInputWeight(int inputWeight) { this.inputWeight = inputWeight; }

    public boolean isWebInputHidden() { return webInputHidden; }
    public void setWebInputHidden(boolean webInputHidden) { this.webInputHidden = webInputHidden; }
}
