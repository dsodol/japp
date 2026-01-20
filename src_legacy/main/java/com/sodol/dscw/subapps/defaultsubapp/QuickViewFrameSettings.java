package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for QuickViewFrame.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code showingSource} — view mode (false=rendered, true=source)</li>
 *   <li>{@code imageZoomMode} — FIT, ACTUAL, or custom percent</li>
 * </ul>
 */
public class QuickViewFrameSettings implements DS_SingleRowSettings {

    @DS_ORM protected boolean showingSource = false;
    @DS_ORM protected String imageZoomMode = "FIT";

    public boolean isShowingSource() { return showingSource; }
    public void setShowingSource(boolean showingSource) { this.showingSource = showingSource; }

    public String getImageZoomMode() { return imageZoomMode; }
    public void setImageZoomMode(String imageZoomMode) { this.imageZoomMode = imageZoomMode; }
}
