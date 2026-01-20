package com.sodol.dscw.subapps.mayak;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for MayakMonitorFrame (singleton).
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code backendsWeight}, {@code toolsWeight} — sash weights</li>
 * </ul>
 */
public class MayakMonitorFrameSettings implements DS_SingleRowSettings {

    @DS_ORM protected int backendsWeight = 60;
    @DS_ORM protected int toolsWeight = 40;

    public int getBackendsWeight() { return backendsWeight; }
    public void setBackendsWeight(int w) { this.backendsWeight = w; }

    public int getToolsWeight() { return toolsWeight; }
    public void setToolsWeight(int w) { this.toolsWeight = w; }
}
