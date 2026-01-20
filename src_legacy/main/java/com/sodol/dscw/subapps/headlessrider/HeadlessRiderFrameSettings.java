package com.sodol.dscw.subapps.headlessrider;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for HeadlessRiderFrame (multi-instance).
 *
 * Persists per-instance:
 * - Sash weights (main and content splits)
 * - Selected project
 * - Permission mode
 */
public class HeadlessRiderFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;
    @DS_ORM protected int mainSashWeight = 80;
    @DS_ORM protected int inputSashWeight = 20;
    @DS_ORM protected int chatSashWeight = 50;
    @DS_ORM protected int logSashWeight = 50;
    @DS_ORM protected String selectedProject = "";
    @DS_ORM protected String permissionMode = "default";

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }

    public int getMainSashWeight() { return mainSashWeight; }
    public void setMainSashWeight(int w) { this.mainSashWeight = w; }

    public int getInputSashWeight() { return inputSashWeight; }
    public void setInputSashWeight(int w) { this.inputSashWeight = w; }

    public int getChatSashWeight() { return chatSashWeight; }
    public void setChatSashWeight(int w) { this.chatSashWeight = w; }

    public int getLogSashWeight() { return logSashWeight; }
    public void setLogSashWeight(int w) { this.logSashWeight = w; }

    public String getSelectedProject() { return selectedProject; }
    public void setSelectedProject(String p) { this.selectedProject = p; }

    public String getPermissionMode() { return permissionMode; }
    public void setPermissionMode(String m) { this.permissionMode = m; }
}
