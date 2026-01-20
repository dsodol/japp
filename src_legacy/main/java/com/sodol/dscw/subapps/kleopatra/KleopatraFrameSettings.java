package com.sodol.dscw.subapps.kleopatra;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRecordFromMultiRow;

/**
 * Settings for KleopatraFrame (multi-instance).
 *
 * Persists per-instance:
 * - Selected model
 * - System prompt
 * - Send key mode
 * - Sash weights
 */
public class KleopatraFrameSettings implements DS_SingleRecordFromMultiRow {

    @DS_ORM protected String instanceId;
    @DS_ORM protected String selectedModel = "claude-sonnet-4-20250514";
    @DS_ORM protected String systemPrompt = "";
    @DS_ORM protected String sendKeyMode = "ctrl_enter";
    @DS_ORM protected int chatSashWeight = 70;
    @DS_ORM protected int logSashWeight = 30;

    @Override
    public String[] getKeyFields() {
        return new String[] {"instanceId"};
    }

    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }

    public String getSelectedModel() { return selectedModel; }
    public void setSelectedModel(String m) { this.selectedModel = m; }

    public String getSystemPrompt() { return systemPrompt; }
    public void setSystemPrompt(String p) { this.systemPrompt = p; }

    public String getSendKeyMode() { return sendKeyMode; }
    public void setSendKeyMode(String m) { this.sendKeyMode = m; }

    public int getChatSashWeight() { return chatSashWeight; }
    public void setChatSashWeight(int w) { this.chatSashWeight = w; }

    public int getLogSashWeight() { return logSashWeight; }
    public void setLogSashWeight(int w) { this.logSashWeight = w; }
}
