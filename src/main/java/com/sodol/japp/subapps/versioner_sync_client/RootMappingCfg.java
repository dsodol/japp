package com.sodol.japp.subapps.versioner_sync_client;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_ORM;

import java.nio.file.Path;

/**
 * Configuration for a single root-to-local-path mapping.
 * Persisted as part of VersionerSyncClientSubapp's rootMappings map.
 */
public class RootMappingCfg implements DS_Cfg {

    @DS_ORM
    protected Path localPath;

    public RootMappingCfg() {
    }

    public RootMappingCfg(Path localPath) {
        this.localPath = localPath;
    }

    public Path getLocalPath() {
        return localPath;
    }

    public void setLocalPath(Path localPath) {
        this.localPath = localPath;
    }

    @Override
    public String toString() {
        return "RootMappingCfg{localPath=" + localPath + "}";
    }
}
