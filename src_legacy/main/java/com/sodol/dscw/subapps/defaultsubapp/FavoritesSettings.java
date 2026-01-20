package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SingleRowSettings;

/**
 * Global favorites settings shared by all file panels.
 *
 * Single instance held in DefaultSubapp, accessed by FileBrowser2Frame and FarFrame.
 */
public class FavoritesSettings implements DS_SingleRowSettings {

    @DS_ORM protected String favorites = "";  // pipe-separated paths

    public String getFavorites() { return favorites; }
    public void setFavorites(String favorites) { this.favorites = favorites; }
}
