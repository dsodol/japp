package com.sodol.dscw.subapps.terminal;

import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for TerminalSubapp.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code createAtStartup} — whether to create terminal on app startup</li>
 *   <li>{@code defaultPanel} — default panel for new instances</li>
 * </ul>
 */
public class TerminalSubappSettings implements DS_SingleRowSettings {

    @DS_ORM protected boolean createAtStartup = false;
    @DS_ORM protected String defaultPanel = PanelName.CENTER_LEFT.name();

    public boolean isCreateAtStartup() { return createAtStartup; }
    public void setCreateAtStartup(boolean create) { this.createAtStartup = create; }

    public String getDefaultPanel() { return defaultPanel; }
    public void setDefaultPanel(String panel) { this.defaultPanel = panel; }
}
