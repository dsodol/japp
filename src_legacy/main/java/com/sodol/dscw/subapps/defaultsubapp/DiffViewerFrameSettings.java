package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for DiffViewerFrame.
 *
 * <p>Persisted fields:
 * <ul>
 *   <li>{@code leftPath} — last left file path</li>
 *   <li>{@code rightPath} — last right file path</li>
 *   <li>{@code sashWeight1} — left pane weight (percent)</li>
 *   <li>{@code sashWeight2} — right pane weight (percent)</li>
 * </ul>
 */
public class DiffViewerFrameSettings implements DS_SingleRowSettings {

    @DS_ORM protected String leftPath = "";
    @DS_ORM protected String rightPath = "";
    @DS_ORM protected int sashWeight1 = 50;
    @DS_ORM protected int sashWeight2 = 50;

    public String getLeftPath() { return leftPath; }
    public void setLeftPath(String leftPath) { this.leftPath = leftPath; }

    public String getRightPath() { return rightPath; }
    public void setRightPath(String rightPath) { this.rightPath = rightPath; }

    public int getSashWeight1() { return sashWeight1; }
    public void setSashWeight1(int sashWeight1) { this.sashWeight1 = sashWeight1; }

    public int getSashWeight2() { return sashWeight2; }
    public void setSashWeight2(int sashWeight2) { this.sashWeight2 = sashWeight2; }
}
