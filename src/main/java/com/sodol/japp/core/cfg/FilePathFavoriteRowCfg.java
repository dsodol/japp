package com.sodol.japp.core.cfg;

/**
 * Single file path favorite entry.
 * Used as element type in FilePathFavoritesCfg map.
 */
public class FilePathFavoriteRowCfg implements DS_Cfg {

    @DS_ORM @DS_Key
    protected String path;

    public FilePathFavoriteRowCfg() {}

    public FilePathFavoriteRowCfg(String path) {
        this.path = path;
    }

    public String getPath() {
        return path;
    }
}
