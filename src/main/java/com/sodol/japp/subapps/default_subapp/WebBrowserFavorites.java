package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;

import java.util.ArrayList;
import java.util.List;

/** Favorite URLs shared by every WebBrowserFrame; stored once per application in its config directory. */
public class WebBrowserFavorites implements DS_SingleRowCfg {

    public static class Favorite implements DS_Cfg {
        @DS_ORM protected String label = "";
        @DS_ORM protected String url = "";

        public Favorite() {}

        public Favorite(String label, String url) {
            this.label = label;
            this.url = url;
        }

        public String getLabel() { return label; }
        public String getUrl() { return url; }
        public void setLabel(String label) { this.label = label; }
        public void setUrl(String url) { this.url = url; }
    }

    @DS_ORM(elementClass = Favorite.class)
    protected List<Favorite> favorites = new ArrayList<>();

    /** Menu - Show favorites bar; the bar also stays hidden while there are no favorites. */
    @DS_ORM protected boolean barVisible = true;

    public List<Favorite> getFavorites() { return favorites; }

    public boolean isBarVisible() { return barVisible; }

    public void setBarVisible(boolean barVisible) { this.barVisible = barVisible; }

    /** The favorite for exactly this URL, or null. */
    public Favorite find(String url) {
        for (Favorite favorite : favorites) {
            if (favorite.getUrl().equals(url)) return favorite;
        }
        return null;
    }

    public void add(String label, String url) { favorites.add(new Favorite(label, url)); }

    public void remove(Favorite favorite) { favorites.remove(favorite); }
}
