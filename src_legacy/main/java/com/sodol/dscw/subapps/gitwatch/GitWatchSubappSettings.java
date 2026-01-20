package com.sodol.dscw.subapps.gitwatch;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for GitWatchSubapp.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code globalPaused} — global pause state for all watched repos</li>
 * </ul>
 *
 * <p>Note: Watched repos are persisted in a separate table (GitWatchRepos).
 */
public class GitWatchSubappSettings implements DS_SingleRowSettings {

    @DS_ORM protected boolean globalPaused = false;

    public boolean isGlobalPaused() { return globalPaused; }
    public void setGlobalPaused(boolean paused) { this.globalPaused = paused; }
}
