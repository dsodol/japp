package com.sodol.dscw.options_dlg;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Settings for AppOptionsDlg - persists dialog size and selected tab.
 */
public class AppOptionsDlgSettings implements DS_SingleRowSettings {

    @DS_ORM protected int width = 600;
    @DS_ORM protected int height = 500;
    @DS_ORM protected int selectedTab = 0;

    public int getWidth() { return width; }
    public void setWidth(int w) { this.width = w; }

    public int getHeight() { return height; }
    public void setHeight(int h) { this.height = h; }

    public int getSelectedTab() { return selectedTab; }
    public void setSelectedTab(int t) { this.selectedTab = t; }
}
