package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for AppInfoFrame.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code autoRefreshEnabled} — auto-refresh checkbox state</li>
 * </ul>
 */
public class AppInfoFrameSettings implements DS_SingleRowSettings {

    @DS_ORM protected boolean autoRefreshEnabled = true;

    public boolean isAutoRefreshEnabled() {
        return autoRefreshEnabled;
    }

    public void setAutoRefreshEnabled(boolean autoRefreshEnabled) {
        this.autoRefreshEnabled = autoRefreshEnabled;
    }
}
