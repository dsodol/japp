package com.sodol.japp.core.cfg;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Shared file path favorites for all FilePanel instances.
 * Owned by BaseApp. Loaded on startup, saved on shutdown.
 */
public class FilePathFavoritesCfg implements DS_SingleRowCfg {

    @DS_ORM(elementClass = FilePathFavoriteRowCfg.class)
    protected Map<String, FilePathFavoriteRowCfg> favorites = new LinkedHashMap<>();

    public void addFavorite(String path) {
        favorites.put(path, new FilePathFavoriteRowCfg(path));
    }

    public void removeFavorite(String path) {
        favorites.remove(path);
    }

    public boolean containsFavorite(String path) {
        return favorites.containsKey(path);
    }

    public Set<String> getFavoritePaths() {
        return favorites.keySet();
    }
}
