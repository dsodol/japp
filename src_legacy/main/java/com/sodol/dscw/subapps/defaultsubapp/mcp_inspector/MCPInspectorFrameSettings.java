package com.sodol.dscw.subapps.defaultsubapp.mcp_inspector;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for MCPInspectorFrame.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code selectedServerIndex} — selected server index</li>
 *   <li>{@code lastManualUrl} — last manual URL</li>
 *   <li>{@code detailLevel} — COMPACT, MEDIUM, or FULL</li>
 * </ul>
 */
public class MCPInspectorFrameSettings implements DS_SingleRowSettings {

    @DS_ORM protected int selectedServerIndex = 0;
    @DS_ORM protected String lastManualUrl = "http://localhost:43875/mcp";
    @DS_ORM protected String detailLevel = "MEDIUM";

    public int getSelectedServerIndex() { return selectedServerIndex; }
    public void setSelectedServerIndex(int selectedServerIndex) { this.selectedServerIndex = selectedServerIndex; }

    public String getLastManualUrl() { return lastManualUrl; }
    public void setLastManualUrl(String lastManualUrl) { this.lastManualUrl = lastManualUrl; }

    public String getDetailLevel() { return detailLevel; }
    public void setDetailLevel(String detailLevel) { this.detailLevel = detailLevel; }
}
