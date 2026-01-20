package com.sodol.dscw.ui;

/**
 * Callback interface for favorites persistence.
 */
public interface FavoritesProvider {
    /** Get saved favorites as pipe-separated paths */
    String getFavorites();
    /** Save favorites as pipe-separated paths */
    void setFavorites(String favorites);
}
