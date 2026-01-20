package com.sodol.dscw.subapps.claude;

import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for ClaudeSubapp.
 */
public class ClaudeSubappSettings implements DS_SingleRowSettings {

    /** Create a Claude instance at startup. Default: false. */
    protected boolean createAtStartup = false;

    /** Default panel for new instances. Default: CENTER_LEFT. */
    protected PanelName defaultPanel = PanelName.CENTER_LEFT;

    /** Send key mode: "Ctrl+Enter", "Shift+Enter", or "Enter". Default: Ctrl+Enter. */
    protected String sendKeyMode = "Ctrl+Enter";

    // Getters and setters

    public boolean isCreateAtStartup() { return createAtStartup; }
    public void setCreateAtStartup(boolean createAtStartup) { this.createAtStartup = createAtStartup; }

    public PanelName getDefaultPanel() { return defaultPanel; }
    public void setDefaultPanel(PanelName defaultPanel) { this.defaultPanel = defaultPanel; }

    public String getSendKeyMode() { return sendKeyMode; }
    public void setSendKeyMode(String sendKeyMode) { this.sendKeyMode = sendKeyMode; }
}
